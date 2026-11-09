import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4273'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4273', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/reviews-api-4273' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
const film = { id: '101', title: 'Phim kiểm thử đánh giá', description: 'Một câu chuyện điện ảnh.', durationMinutes: 90, ageRating: 'P', releaseDate: '2026-10-01', genres: [], director: null, country: null, language: null, publication: 'PUBLISHED', status: 'unscheduled', posterUrl: null, backdropUrl: null, trailerVideoId: null, version: '0', hasShowtime: false }
const review = { id: '501', author: 'Khán giả', avatarUrl: null, rating: 4, comment: '<script>window.reviewExecuted=true</script>\nCảm nhận an toàn.', createdAt: '2026-11-01T00:00:00Z', editedAt: null }
async function setup({ signed = true, eligibility = 'ELIGIBLE', hidden = false } = {}) {
  const context = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 390, height: 844 } }), page = await context.newPage(), calls = []
  let error = false, own = hidden ? { review, status: 'HIDDEN', moderationReason: 'Cần kiểm duyệt', version: '2' } : null
  await context.route(base + '/api/**', async r => {
    const req = r.request(), url = new URL(req.url()), p = url.pathname
    if (p === '/api/auth/refresh') return r.fulfill(signed ? { json: { accessToken: 'fixture-memory', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture-family', user: { accountId: '2', fullName: 'Khán giả', role: 'CUSTOMER' } } } : { status: 401, json: {} })
    if (p === '/api/auth/csrf') return r.fulfill({ json: { token: 'fixture-csrf', headerName: 'X-XSRF-TOKEN' } })
    if (p === '/api/movies/101') return r.fulfill({ json: film })
    if (p === '/api/showtimes') return r.fulfill({ json: [] })
    if (p === '/api/movies/101/reviews/me') return r.fulfill({ json: { eligibility, eligibleAt: '2099-12-31T00:00:00Z', own } })
    if (p.startsWith('/api/movies/101/reviews')) {
      if (req.method() !== 'GET') {
        calls.push(req.postDataJSON()); assert.equal(req.headers()['x-xsrf-token'], 'fixture-csrf')
        if (error) return r.fulfill({ status: 503, json: { message: 'Chưa xác nhận kết quả.' } })
        const input = req.postDataJSON(); own = { review: { ...review, comment: input.comment, rating: input.rating }, status: hidden ? 'HIDDEN' : 'VISIBLE', moderationReason: hidden ? 'Cần kiểm duyệt' : null, version: '3' }; return r.fulfill({ json: own })
      }
      if (error) return r.fulfill({ status: 503, json: {} })
      return r.fulfill({ json: { items: hidden ? [] : own ? [own.review] : [], summary: { average: hidden || !own ? null : own.review.rating, total: hidden || !own ? 0 : 1 }, page: Number(url.searchParams.get('page')), size: 6 } })
    }
    return r.fulfill({ status: 404, json: {} })
  })
  page.setDefaultTimeout(12000)
  return { page, context, calls, fail: v => { error = v } }
}
test('anonymous, no-ticket and waiting states explain backend eligibility without a create form', async () => {
  for (const options of [{ signed: false }, { eligibility: 'NO_ELIGIBLE_TICKET' }, { eligibility: 'WAITING_FOR_END' }]) {
    const s = await setup(options)
    try {
      await s.page.goto(base + '/movies/101'); await s.page.getByRole('heading', { name: 'Đánh giá từ khán giả', exact: true }).waitFor()
      if (options.signed === false) { const link = s.page.getByRole('link', { name: 'Đăng nhập để đánh giá', exact: true }); await link.waitFor(); assert.match(await link.getAttribute('href'), /returnTo=/) }
      else await s.page.getByText(options.eligibility === 'WAITING_FOR_END' ? /Bạn có vé hợp lệ/ : /Cần mua vé, được xác nhận/).waitFor()
      assert.equal(await s.page.locator('.review-form').count(), 0)
    } finally { await s.context.close() }
  }
})
test('keyboard stars, trimmed validation, mutation and own review never duplicate or execute markup', async () => {
  const s = await setup()
  try {
    await s.page.goto(base + '/movies/101'); const radio = s.page.getByRole('radio', { name: '1 ★', exact: true }); await radio.focus(); await s.page.keyboard.press('ArrowRight')
    assert.equal(await s.page.getByRole('radio', { name: '2 ★', exact: true }).isChecked(), true)
    await s.page.getByLabel('Nhận xét', { exact: true }).fill('   ngắn    '); assert.equal(await s.page.getByRole('button', { name: 'Gửi đánh giá', exact: true }).isDisabled(), true)
    await s.page.getByLabel('Nhận xét', { exact: true }).fill('  ' + review.comment + '  '); await s.page.getByRole('button', { name: 'Gửi đánh giá', exact: true }).click()
    await s.page.getByRole('heading', { name: 'Đánh giá của bạn', exact: true }).waitFor(); assert.equal(await s.page.locator('.cinema-reviews .review-comment').count(), 1)
    assert.equal(s.calls[0].comment, review.comment); assert.equal(await s.page.evaluate(() => window.reviewExecuted), undefined)
    assert.equal(await s.page.locator('.cinema-reviews script').count(), 0)
    assert.equal(await s.page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
  } finally { await s.context.close() }
})
test('hidden own review retains reason on edit; error blocks repeated submits and public retry recovers', async () => {
  const s = await setup({ hidden: true })
  try {
    await s.page.goto(base + '/movies/101'); await s.page.getByText('Đang bị ẩn · Lý do: Cần kiểm duyệt', { exact: true }).waitFor()
    await s.page.getByRole('button', { name: 'Sửa đánh giá', exact: true }).click(); await s.page.getByLabel('Nhận xét', { exact: true }).fill('Nội dung khách cập nhật hợp lệ.')
    s.fail(true); await s.page.getByRole('button', { name: 'Lưu đánh giá', exact: true }).click(); await s.page.getByRole('button', { name: 'Tải lại trang để kiểm tra', exact: true }).waitFor()
    assert.equal(await s.page.getByRole('button', { name: 'Lưu đánh giá', exact: true }).isDisabled(), true); assert.equal(s.calls.length, 1)
    s.fail(false); await s.page.reload(); await s.page.getByText('Đang bị ẩn · Lý do: Cần kiểm duyệt', { exact: true }).waitFor()
  } finally { await s.context.close() }
})

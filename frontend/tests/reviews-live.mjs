import { before, after, test } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4272', api = process.env.CINEMA_LIVE_REVIEW_API, movie = process.env.CINEMA_LIVE_REVIEW_MOVIE
assert.match(api || '', /^http:\/\/127\.0\.0\.1:\d+$/)
assert.notEqual(api, 'http://127.0.0.1:8080')
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4272', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: api, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/reviews-live-4272' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function context(admin = false) {
  const c = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 1440, height: 1000 } })
  const prefix = admin ? 'CINEMA_LIVE_REVIEW_ADMIN_' : 'CINEMA_LIVE_REVIEW_'
  // Only cookie/session bootstrap is intercepted; all review/movie/CSRF HTTP requests use SQL Server test.
  await c.route(api + '/api/auth/refresh', r => r.fulfill({ headers: { 'Access-Control-Allow-Origin': base, 'Access-Control-Allow-Credentials': 'true' }, json: {
    accessToken: process.env[prefix + 'TOKEN'], expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: process.env[prefix + 'FAMILY'],
    user: { accountId: process.env[prefix + 'ACCOUNT'], fullName: 'Khán giả test', role: admin ? 'ADMIN' : 'CUSTOMER' },
  } }))
  return c
}
async function shot(page, name) {
  if (!process.env.CINEMA_REVIEWS_QA_DIR) return
  await mkdir(process.env.CINEMA_REVIEWS_QA_DIR, { recursive: true })
  await page.screenshot({ path: process.env.CINEMA_REVIEWS_QA_DIR + '/' + name + '.png', fullPage: false })
}
test('customer and admin use real SQL review lifecycle; hidden edits remain hidden; responsive and inert text', { timeout: 120000 }, async () => {
  const customer = await context(), admin = await context(true), page = await customer.newPage(), ap = await admin.newPage()
  const errors = []; page.on('pageerror', e => errors.push(e.message)); ap.on('pageerror', e => errors.push(e.message))
  page.setDefaultTimeout(15000); ap.setDefaultTimeout(15000)
  try {
    await page.goto(base + '/movies/' + movie, { waitUntil: 'domcontentloaded' })
    await page.getByRole('heading', { name: 'Đánh giá từ khán giả', exact: true }).waitFor()
    await page.getByRole('radio', { name: '4 ★', exact: true }).check()
    await page.locator('.review-form').scrollIntoViewIfNeeded(); await shot(page, 'reviews-form-live')
    const text = '<script>window.reviewExecuted=true</script>\nCâu chuyện có nhiều điều để suy nghĩ.'
    await page.getByLabel('Nhận xét', { exact: true }).fill(text)
    await page.getByRole('button', { name: 'Gửi đánh giá', exact: true }).click()
    await page.getByRole('heading', { name: 'Đánh giá của bạn', exact: true }).waitFor()
    assert.equal(await page.locator('.cinema-reviews .review-comment').count(), 1)
    assert.equal(await page.evaluate(() => window.reviewExecuted), undefined)
    await page.locator('.cinema-reviews').scrollIntoViewIfNeeded(); await shot(page, 'reviews-desktop-live')
    await page.setViewportSize({ width: 390, height: 844 }); await page.locator('.cinema-reviews').scrollIntoViewIfNeeded(); await shot(page, 'reviews-mobile-live')
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    await ap.goto(base + '/admin/reviews', { waitUntil: 'domcontentloaded' })
    await ap.getByRole('button', { name: 'Xem chi tiết', exact: true }).first().click()
    await ap.getByRole('button', { name: 'Ẩn đánh giá', exact: true }).click()
    await ap.locator('.swal2-textarea').fill('Kiểm duyệt fixture tự động')
    await ap.locator('.swal2-popup').getByRole('button', { name: 'Ẩn đánh giá', exact: true }).click()
    await ap.getByRole('button', { name: 'Hiện lại đánh giá', exact: true }).waitFor(); await shot(ap, 'reviews-admin-live')
    await page.reload(); await page.getByText('Đang bị ẩn · Lý do: Kiểm duyệt fixture tự động', { exact: true }).waitFor()
    await page.getByRole('button', { name: 'Sửa đánh giá', exact: true }).click()
    await page.getByLabel('Nhận xét', { exact: true }).fill('Nhận xét đã cập nhật nhưng vẫn chờ kiểm duyệt.')
    await page.getByRole('button', { name: 'Lưu đánh giá', exact: true }).click()
    await page.getByText('Đang bị ẩn · Lý do: Kiểm duyệt fixture tự động', { exact: true }).waitFor()
    const hidden = await (await fetch(api + `/api/movies/${movie}/reviews`)).json(); assert.equal(hidden.summary.total, 0)
    await ap.reload(); await ap.getByRole('button', { name: 'Xem chi tiết', exact: true }).first().click()
    await ap.getByRole('button', { name: 'Hiện lại đánh giá', exact: true }).click()
    await ap.locator('.swal2-popup').getByRole('button', { name: 'Hiện lại', exact: true }).click()
    await ap.getByRole('button', { name: 'Ẩn đánh giá', exact: true }).waitFor()
    const visible = await (await fetch(api + `/api/movies/${movie}/reviews`)).json(); assert.equal(visible.summary.average, 4)
    await page.reload(); await page.getByRole('button', { name: 'Xóa đánh giá', exact: true }).click()
    await page.locator('.swal2-popup').getByRole('button', { name: 'Xóa đánh giá', exact: true }).click()
    await page.getByRole('button', { name: 'Gửi đánh giá', exact: true }).waitFor()
    assert.equal((await (await fetch(api + `/api/movies/${movie}/reviews`)).json()).summary.total, 0)
    assert.deepEqual(errors, [])
  } finally { await customer.close(); await admin.close() }
})

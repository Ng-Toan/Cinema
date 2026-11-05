import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'
const base = 'http://127.0.0.1:4184', apiBase = 'http://127.0.0.1:4185'
let browser
const servers = []
async function start(url, source) {
  const server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', new URL(url).port, '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'demo', VITE_API_BASE_URL: url, VITE_CINEMA_DATA_SOURCE: source, VITE_CINEMA_CATALOGUE_SOURCE: source, CINEMA_VITE_CACHE_DIR: `node_modules/.tmp/vite-stage1-${new URL(url).port}` } })
  servers.push(server)
  for (let i = 0; i < 100; i++) { try { if ((await fetch(url)).ok) return } catch { /* starting */ } if (server.exitCode !== null) throw new Error('UI test server exited'); await delay(100) }
  throw new Error('UI test server did not start')
}
before(async () => { await start(base, 'mock'); await start(apiBase, 'api'); browser = await chromium.launch({ headless: true }) })
after(async () => { await browser?.close(); servers.forEach(server => server.kill()) })
const id = '9007199254740993'

test('desktop gallery fills the right edge while looping a three-film catalogue', async () => {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  try {
    await page.goto(base + '/?mockCount=3#films')
    await page.locator('#films[data-gallery-motion="playing"]').waitFor()
    const track = page.locator('#posterTrack')
    assert.ok(await track.locator('[data-gallery-copy]:not([hidden])').count())
    for (let step = 0; step < 4; step++) {
      if (step) await page.getByRole('button', { name: 'Phim tiếp' }).click()
      await page.waitForFunction(() => {
        const edge = document.querySelector('.poster-window').getBoundingClientRect().right
        return [...document.querySelectorAll('#posterTrack .poster:not([hidden])')].some(card => {
          const { left, right } = card.getBoundingClientRect()
          return left < edge && right >= edge - 110
        })
      }, { }, { timeout: 2000 })
    }
  } finally { await page.close() }
})
async function pageAt(path, options = {}) {
  const page = await browser.newPage({ viewport: options.mobile ? { width: 390, height: 844 } : { width: 1280, height: 800 }, reducedMotion: 'reduce' })
  let requests = 0
  await page.route('**/api/auth/**', route => { requests++; return route.abort() })
  await page.goto(base + path)
  return { page, calls: () => requests }
}
test('gallery → movie → date/showtime → demo login returns exact string IDs; refresh/back/forward', async () => {
  const { page, calls } = await pageAt('/')
  try {
    await page.locator('#posterTrack .poster').first().waitFor()
    assert.equal(await page.locator('#posterTrack .poster:not([data-gallery-copy])').count(), 6)
    await page.getByRole('link', { name: 'Xem phim Thanh Gươm Diệt Quỷ: Vô Hạn Thành', exact: true }).click()
    await page.waitForURL(url => url.pathname.startsWith('/movies/'))
    assert.equal(new URL(page.url()).pathname, `/movies/${id}`, 'poster must open its own movie ID')
    await page.getByRole('heading', { name: 'Thanh Gươm Diệt Quỷ: Vô Hạn Thành', exact: true }).waitFor()
    assert.equal(new URL(page.url()).pathname, `/movies/${id}`)
    await page.locator('.date-strip button').nth(1).click()
    await page.locator('.showtime-list button:enabled').first().click()
    const selected = new URL(page.url()).searchParams.get('showtimeId')
    assert.ok(selected.startsWith(id))
    await page.getByRole('link', { name: 'Đăng nhập demo và trở lại suất này', exact: true }).click()
    await page.getByLabel('Email', { exact: true }).fill('viewer@example.test')
    await page.getByLabel('Mật khẩu', { exact: true }).fill('DemoOnly2026')
    await page.getByRole('button', { name: 'Đăng nhập demo', exact: true }).click()
    await page.waitForURL(url => url.pathname === `/movies/${id}`)
    assert.equal(new URL(page.url()).searchParams.get('showtimeId'), selected)
    await page.getByRole('link', { name: 'Chọn ghế cho suất này', exact: true }).waitFor()
    assert.equal(calls(), 0)
    const saved = await page.evaluate(() => ({ local: { ...localStorage }, session: { ...sessionStorage } }))
    assert.ok(!JSON.stringify(saved).includes('DemoOnly2026'))
    assert.equal(saved.local['cinema.auth.last-email.demo.v1'], 'viewer@example.test')
    assert.equal(saved.local['cinema.auth.last-email.api.v1'], undefined, 'demo must not overwrite the real login email')
    const otherLocal = { ...saved.local }
    delete otherLocal['cinema.auth.last-email.demo.v1']
    assert.ok(!JSON.stringify({ local: otherLocal, session: saved.session }).includes('viewer@example.test'), 'email belongs only in the dedicated remembered-email key')
    assert.deepEqual(JSON.parse(saved.session['cinema.demo.session.v1']), { kind: 'demo', displayName: 'Khách demo' })
    await page.reload(); await page.locator('.stage-notice').waitFor()
    await page.getByRole('navigation', { name: 'Điều hướng chính', exact: true }).getByRole('link', { name: 'Phim', exact: true }).click(); await page.locator('#posterTrack .poster').first().waitFor()
    await page.goBack(); await page.locator('.stage-notice').waitFor()
    await page.goForward(); await page.locator('#posterTrack .poster').first().waitFor()
  } finally { await page.close() }
})
test('schedule sold-out/unreleased/no-shows, trailer, reviews, unknown movie and invalid selection', async () => {
  const { page } = await pageAt(`/movies/${id}`)
  try {
    await page.getByRole('button', { name: 'Xem trailer', exact: true }).click()
    await page.getByRole('dialog', { name: /Trailer/ }).waitFor()
    await page.keyboard.press('Escape')
    assert.equal(await page.getByRole('button', { name: 'Xem trailer', exact: true }).evaluate(button => button === document.activeElement), true, 'StrictMode modal cleanup returns focus to its opener')
    await page.locator('.date-strip button').nth(2).click()
    // The previous day already has one disabled slot. Wait for the new day's full render.
    await page.waitForFunction(() => document.querySelectorAll('.showtime-list button:disabled').length === 3)
    assert.equal(await page.locator('.showtime-list button:disabled').count(), 3)
    await page.locator('.date-strip button').nth(3).click(); await page.getByText('Chưa mở bán cho ngày này.', { exact: false }).waitFor()
    await page.locator('.date-strip button').nth(4).click(); await page.getByText('Không có suất chiếu trong ngày này.', { exact: true }).waitFor()
    await page.getByRole('button', { name: 'Sau', exact: true }).click(); await page.getByText('Trang 2/2', { exact: true }).waitFor()
    await page.goto(base + `/movies/${id}?date=2099-01-01&showtimeId=missing`); await page.getByText('Ngày đã chọn không có trong lịch hiện tại.', { exact: false }).waitFor()
    await page.goto(base + '/movies/does-not-exist'); await page.getByRole('heading', { name: 'Chưa thể mở bộ phim này', exact: true }).waitFor()
    await page.goto(base + '/not-a-route'); await page.getByRole('heading', { name: 'Không tìm thấy trang', exact: true }).waitFor()
  } finally { await page.close() }
})
test('quick picker shares movie/showtime contract; only one dialog during auth transition', async () => {
  const { page } = await pageAt('/?booking=1')
  try {
    await page.getByLabel('Phim bạn muốn xem').selectOption(id)
    assert.ok((await page.locator('.hero video').evaluateAll(videos => videos.every(video => video.paused))), 'direct quick-booking pauses both banner videos')
    await page.locator('.date-strip button').nth(1).click(); await page.locator('.showtime-list button:enabled').first().click()
    const selected = new URL(page.url()).searchParams.get('showtimeId')
    await page.getByRole('link', { name: 'Đăng nhập demo và trở lại suất này', exact: true }).click()
    await page.locator('.auth-dialog[open]').waitFor()
    assert.equal(await page.locator('dialog[open]').count(), 1)
    await page.getByLabel('Email', { exact: true }).fill('quick@example.test'); await page.getByLabel('Mật khẩu', { exact: true }).fill('DemoOnly2026')
    await page.getByRole('button', { name: 'Đăng nhập demo', exact: true }).click(); await page.waitForURL(url => url.pathname === `/movies/${id}`)
    assert.equal(new URL(page.url()).searchParams.get('showtimeId'), selected)
  } finally { await page.close() }
})
test('demo recovery validates OTP/mismatch, consumes metadata and never sends mail or stores passwords', async () => {
  const { page, calls } = await pageAt('/forgot-password')
  try {
    await page.getByLabel('Email', { exact: true }).fill('recovery@example.test'); await page.getByRole('button', { name: 'Gửi mã demo', exact: true }).click()
    await page.getByLabel('Mã OTP demo gồm 6 chữ số').fill('000000'); await page.getByRole('button', { name: 'Xác minh mã demo', exact: true }).click()
    await page.getByRole('alert').filter({ hasText: 'không đúng' }).waitFor()
    await page.getByLabel('Mã OTP demo gồm 6 chữ số').fill('123456'); await page.getByRole('button', { name: 'Xác minh mã demo', exact: true }).click()
    await page.waitForURL(url => url.pathname === '/reset-password')
    await page.reload(); await page.getByLabel('Mật khẩu mới', { exact: true }).fill('DemoOnly2026')
    await page.getByLabel('Xác nhận mật khẩu mới', { exact: true }).fill('Different2026'); await page.getByRole('button', { name: 'Xác nhận mật khẩu mới', exact: true }).click()
    await page.getByRole('alert').filter({ hasText: 'trùng khớp' }).waitFor()
    await page.getByLabel('Xác nhận mật khẩu mới', { exact: true }).fill('DemoOnly2026'); await page.getByRole('button', { name: 'Xác nhận mật khẩu mới', exact: true }).click()
    await page.getByRole('heading', { name: 'Đã hoàn tất mô phỏng', exact: true }).waitFor()
    assert.equal(calls(), 0)
    assert.equal(await page.evaluate(() => sessionStorage.getItem('cinema.demo.recovery.v1')), null)
    assert.ok(!await page.evaluate(() => JSON.stringify({ ...sessionStorage }).includes('DemoOnly2026')))
    await page.goto(base + '/reset-password'); await page.getByRole('link', { name: 'Yêu cầu mã mới', exact: true }).waitFor()
  } finally { await page.close() }
})
test('mobile fullscreen/focus/escape; gallery counts/loading/error/empty and API never falls back', async () => {
  const { page } = await pageAt('/', { mobile: true })
  try {
    await page.getByRole('button', { name: 'Đăng nhập ↗', exact: true }).click(); await page.locator('.auth-dialog[open]').waitFor()
    const box = await page.locator('.auth-dialog').boundingBox(); assert.ok(box.width <= 391 && box.height >= 843)
    await page.keyboard.press('Escape'); await page.locator('.auth-dialog').waitFor({ state: 'detached' })
    for (const count of [1, 2, 3, 6]) { await page.goto(base + `/?mockCount=${count}`); try { await page.locator('#posterTrack .poster').first().waitFor({timeout:10000}) } catch { throw new Error('Gallery count '+count+': '+await page.locator('#films').innerText()) } assert.equal(await page.locator('#posterTrack .poster:not([data-gallery-copy])').count(), count); assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)) }
    await page.goto(base + '/?mockState=empty'); await page.getByText('Chưa có phim được công bố.', { exact: true }).waitFor()
    await page.goto(base + '/?mockState=error'); await page.getByRole('heading', { name: 'Chưa thể tải danh sách phim', exact: true }).waitFor()
    await page.goto(base + '/?mockDelay=5000'); await page.getByText('Đang tải phim…', { exact: true }).waitFor()
    await page.route(apiBase+'/api/**', route => route.fulfill({ status: 503, json: { message: 'test outage' } }))
    await page.goto(apiBase); await page.getByRole('heading', { name: 'Chưa thể tải danh sách phim', exact: true }).waitFor()
    assert.equal(await page.locator('#posterTrack .poster:not([data-gallery-copy])').count(), 0)
    assert.equal(await page.getByText('Demo giao diện', { exact: true }).count(), 0)
    await page.unroute(apiBase+'/api/**')
    await page.route(apiBase+'/api/**', route => route.fulfill({ status: 200, json: { invalid: true } }))
    await page.reload(); await page.getByRole('heading', { name: 'Chưa thể tải danh sách phim', exact: true }).waitFor()
    assert.equal(await page.locator('#posterTrack .poster:not([data-gallery-copy])').count(), 0)
  } finally { await page.close() }
})
test('demo login failure and expired recovery remain recoverable without real HTTP', async () => {
  const { page, calls } = await pageAt('/login?mockState=auth-error')
  try {
    await page.getByLabel('Email', { exact: true }).fill('viewer@example.test'); await page.getByLabel('Mật khẩu', { exact: true }).fill('DemoOnly2026')
    await page.getByRole('button', { name: 'Đăng nhập demo', exact: true }).click()
    await page.getByRole('alert').filter({ hasText: 'Không thể xử lý' }).waitFor()
    assert.equal(new URL(page.url()).pathname, '/login')
    await page.goto(base + '/forgot-password?mockState=otp-expired')
    await page.getByLabel('Email', { exact: true }).fill('viewer@example.test'); await page.getByRole('button', { name: 'Gửi mã demo', exact: true }).click()
    await page.getByLabel('Mã OTP demo gồm 6 chữ số').fill('123456'); await page.getByRole('button', { name: 'Xác minh mã demo', exact: true }).click()
    await page.getByRole('alert').filter({ hasText: 'hết hạn' }).waitFor()
    assert.equal(await page.getByRole('button', { name: /Gửi lại sau/ }).isDisabled(), true)
    assert.equal(calls(), 0)
  } finally { await page.close() }
})

import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'
const base = 'http://127.0.0.1:4190', movieId = '9007199254740993'
let server, apiServer, browser
async function capture(page, name) { if (process.env.CINEMA_QA_DIR) await page.screenshot({ path: process.env.CINEMA_QA_DIR + '/' + name + '.png', fullPage: true }) }
before(async () => {
 server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4190', '--strictPort'], { stdio: 'ignore', env: { ...process.env, VITE_CINEMA_DATA_SOURCE: 'mock', CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/vite-stage2-4190' } })
 for (let i = 0; i < 100; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } if (server.exitCode !== null) throw new Error('test Vite exited'); await delay(100) }
 apiServer = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4191', '--strictPort'], { stdio: 'ignore', env: { ...process.env, VITE_CINEMA_DATA_SOURCE: 'api', CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/vite-stage2-4191' } })
 for (let i = 0; i < 100; i++) { try { if ((await fetch('http://127.0.0.1:4191')).ok) break } catch { /* starting */ } if (apiServer.exitCode !== null) throw new Error('API test Vite exited'); await delay(100) }
 browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill(); apiServer?.kill() })
async function pageFor(mobile = false) {
 const page = await browser.newPage({ viewport: mobile ? { width: 390, height: 844 } : { width: 1280, height: 900 }, reducedMotion: 'reduce' })
 let calls = 0
 await page.route(base + '/api/**', route => { calls++; return route.abort() })
 return { page, calls: () => calls }
}
async function login(page) { await page.getByLabel('Email', { exact: true }).fill('demo@example.test'); await page.getByLabel('Mật khẩu', { exact: true }).fill('DemoOnly2026'); await page.getByRole('button', { name: 'Đăng nhập demo', exact: true }).click() }
async function startBooking(page, scenario = '') {
 await page.goto(base + '/movies/' + movieId + (scenario ? '?mockState=' + scenario : ''))
 await page.locator('.date-strip button').nth(1).click(); await page.locator('.showtime-list button:enabled').first().click()
 await page.getByRole('button', { name: 'Tiếp tục với suất này', exact: true }).click()
 await page.getByRole('link', { name: 'Chọn ghế cho suất này', exact: true }).click()
 await page.getByRole('link', { name: 'Đăng nhập demo để tiếp tục', exact: true }).click(); await login(page)
 await page.getByRole('heading', { name: 'Khoảng riêng của bạn.', exact: true }).waitFor()
}
test('full customer journey keeps IDs/deadline/food, creates one order and QR, notifications/refund/logout', async () => {
 const { page, calls } = await pageFor()
 try {
  await page.goto(base); await page.locator('#posterTrack .poster').first().waitFor(); await capture(page, 'homepage-reference'); await page.getByRole('link', { name: 'Xem phim Thanh Gươm Diệt Quỷ: Vô Hạn Thành', exact: true }).click()
  await page.locator('.date-strip button').nth(1).click(); await page.locator('.showtime-list button:enabled').first().click()
  const selected = new URL(page.url()).searchParams.get('showtimeId')
  await page.getByRole('button', { name: 'Tiếp tục với suất này', exact: true }).click(); await page.getByRole('link', { name: 'Chọn ghế cho suất này' }).click()
  await page.getByRole('link', { name: 'Đăng nhập demo để tiếp tục' }).click(); await login(page)
  await page.getByRole('button', { name: 'A1, Thường, Trống', exact: true }).click(); await page.getByRole('button', { name: 'A2, Thường, Trống', exact: true }).click()
  await capture(page, 'seats-desktop'); await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click(); await page.getByRole('heading', { name: 'Phim hay, bắp thơm.' }).waitFor(); await capture(page, 'food-desktop')
  const stored = await page.evaluate(() => JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')))
  const deadline = stored.holds[selected].expiresAt
  assert.equal(stored.holds[selected].show.id, selected)
  await page.getByRole('button', { name: 'Thêm Bắp rang', exact: true }).click(); await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click()
  await page.getByRole('heading', { name: 'Sẵn sàng cho buổi phim?' }).waitFor(); await page.reload(); await page.getByRole('heading', { name: 'Sẵn sàng cho buổi phim?' }).waitFor()
  assert.equal(await page.evaluate(id => JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')).holds[id].expiresAt, selected), deadline)
  assert.ok((await page.locator('.booking-summary').innerText()).includes('215.000')); await capture(page, 'payment-desktop')
  await page.getByRole('button', { name: 'Thanh toán demo', exact: true }).dblclick()
  await page.getByRole('heading', { name: 'Đã thanh toán', exact: true }).waitFor()
  assert.equal(await page.evaluate(() => JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')).orders.length), 1)
  await page.getByRole('button', { name: 'Mở vé QR minh họa' }).click(); await page.getByRole('dialog').waitFor(); await page.locator('canvas').waitFor()
  assert.ok(await page.locator('canvas').evaluate(canvas => canvas.width > 0)); await capture(page, 'ticket-desktop'); await page.keyboard.press('Escape')
  await page.reload(); await page.getByRole('heading', { name: 'Đã thanh toán', exact: true }).waitFor()
  await page.getByRole('link', { name: /Thông báo,/ }).click(); await page.getByRole('button', { name: 'Đánh dấu tất cả đã đọc' }).click(); await page.getByLabel('Chỉ chưa đọc').check(); await page.getByRole('heading', { name: 'Bạn đã xem hết thông báo' }).waitFor()
  await page.getByRole('link', { name: 'Đơn của tôi', exact: true }).click(); await page.locator('.order-card').click(); await page.getByRole('button', { name: 'Hủy toàn đơn demo' }).click(); await page.getByRole('button', { name: 'Xác nhận hủy demo' }).click(); await page.getByRole('heading', { name: 'Đã hoàn demo', exact: true }).waitFor()
  await page.getByRole('button', { name: 'Đăng xuất demo', exact: true }).click(); await page.locator('#posterTrack .poster').first().waitFor()
  assert.equal(await page.evaluate(() => sessionStorage.getItem('cinema.demo.customer.v2')), null)
  assert.equal(calls(), 0)
 } finally { await page.close() }
})
test('mobile profile/security/content, no overflow and missing direct URLs', async () => {
 const { page } = await pageFor(true)
 try {
  await startBooking(page); await capture(page, 'seats-mobile')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await page.getByRole('button', { name: 'A1, Thường, Trống', exact: true }).focus(); await page.keyboard.press('Space')
  await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click(); await page.getByRole('button', { name: 'Bỏ qua bắp nước' }).click(); await page.getByRole('heading', { name: 'Sẵn sàng cho buổi phim?' }).waitFor(); await capture(page, 'payment-mobile')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await page.goto(base + '/account'); await page.getByLabel('Họ tên demo').fill('Khách thử'); await page.getByRole('button', { name: 'Lưu hồ sơ demo' }).click(); await page.getByText('Đã lưu hồ sơ demo trong phiên này.').waitFor()
  await page.getByRole('button', { name: 'Bảo mật', exact: true }).click(); await page.getByLabel('Mật khẩu cũ demo').fill('PreviousOnly'); await page.getByLabel('Mật khẩu mới demo').fill('NextDemo2026'); await page.getByLabel('Xác nhận mật khẩu demo').fill('WrongDemo2026'); await page.getByRole('button', { name: 'Mô phỏng đổi mật khẩu' }).click(); await page.getByText('Mật khẩu xác nhận chưa trùng khớp.').waitFor()
  await page.getByLabel('Xác nhận mật khẩu demo').fill('NextDemo2026'); await page.getByRole('button', { name: 'Mô phỏng đổi mật khẩu' }).click(); await page.getByText('Đã hoàn tất mô phỏng.', { exact: false }).waitFor(); assert.ok(!await page.evaluate(() => JSON.stringify({ ...sessionStorage }).includes('NextDemo2026')))
  await page.goto(base + '/news'); await page.locator('.news-card').first().click(); await page.locator('.article-cover').waitFor(); assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await page.goto(base + '/news/missing'); await page.getByRole('heading', { name: 'Không tìm thấy bài viết' }).waitFor()
  await page.goto(base + '/orders/missing'); await page.getByRole('heading', { name: 'Không tìm thấy đơn demo' }).waitFor()
  await page.goto(base + '/booking?movieId=bad&date=bad&showtimeId=bad'); await page.getByRole('heading', { name: 'Không tìm thấy lựa chọn phù hợp' }).waitFor()
  for (const slug of ['about', 'contact', 'guide', 'policies']) { await page.goto(base + '/info/' + slug); await page.locator('.editorial h2').waitFor() }
 } finally { await page.close() }
})


test('conflict and expiry recover without resurrecting old hold; pending ignores success query', async () => {
 const { page, calls } = await pageFor(true)
 try {
  await startBooking(page, 'conflict'); await page.getByRole('button', { name: 'A1, Thường, Trống', exact: true }).click(); await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click(); await page.getByRole('alert').filter({ hasText: 'Chưa giữ ghế nào' }).waitFor()
  assert.equal(Object.keys(await page.evaluate(() => JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')).holds)).length, 0)
  const path = new URL(page.url()).pathname + new URL(page.url()).search
  await page.goto(base + path + '&mockState=short-hold'); await page.getByRole('button', { name: 'A2, Thường, Trống', exact: true }).click(); await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click(); await page.getByRole('heading', { name: 'Phim hay, bắp thơm.' }).waitFor()
  const before = await page.evaluate(() => Object.values(JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')).holds)[0].expiresAt)
  await page.reload(); await page.getByRole('heading', { name: 'Phim hay, bắp thơm.' }).waitFor()
  await page.clock.install(); await page.clock.fastForward(11000); await page.getByRole('heading', { name: 'Giữ ghế không còn hiệu lực' }).waitFor()
  assert.equal(await page.evaluate(() => Object.values(JSON.parse(sessionStorage.getItem('cinema.demo.customer.v2')).holds)[0].expiresAt), before)
  await page.clock.resume(); await page.getByRole('button', { name: 'Chọn lại ghế', exact: true }).click(); await page.getByRole('button', { name: 'A2, Thường, Trống', exact: true }).click()
  const pendingUrl = new URL(page.url()); pendingUrl.searchParams.set('mockState', 'payment-pending'); await page.goto(pendingUrl.toString()); await page.getByRole('button', { name: 'A2, Thường, Trống', exact: true }).click(); await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click(); await page.getByRole('button', { name: 'Bỏ qua bắp nước', exact: true }).click(); await page.getByRole('button', { name: 'Thanh toán demo', exact: true }).click(); await page.getByRole('heading', { name: 'Chờ xác nhận', exact: true }).waitFor()
  await page.goto(page.url() + '?success=true&vnp_ResponseCode=00'); await page.getByRole('heading', { name: 'Chờ xác nhận', exact: true }).waitFor(); assert.equal(await page.getByRole('button', { name: 'Mở vé QR minh họa' }).count(), 0)
  await page.clock.fastForward(2500); await page.getByRole('button', { name: 'Kiểm tra lại trạng thái', exact: true }).click(); await page.getByRole('heading', { name: 'Đã thanh toán', exact: true }).waitFor(); assert.equal(calls(), 0)
 } finally { await page.close() }
})



test('new API capabilities never guess financial endpoints; content empty/error/loading remain recoverable', async () => {
 const { page } = await pageFor()
 try {
  let requests = 0
  await page.route('http://127.0.0.1:4191/api/**', route => { requests++; return route.abort() })
  await page.goto('http://127.0.0.1:4191/booking?movieId=x&showtimeId=y&date=z'); await page.getByRole('heading', { name: 'Chức năng chưa được nối API', exact: true }).waitFor(); assert.equal(requests, 0)
  await page.goto(base + '/news?mockState=empty'); await page.getByText('Chưa có bài viết nào.', { exact: true }).waitFor()
  await page.goto(base + '/news?mockState=error'); await page.getByRole('heading', { name: 'Chưa thể tải dữ liệu', exact: true }).waitFor(); await page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await page.getByRole('heading', { name: 'Chưa thể tải dữ liệu', exact: true }).waitFor()
  await page.goto(base + '/news?mockDelay=5000'); await page.getByText('Đang tải trải nghiệm của bạn…', { exact: true }).waitFor()
 } finally { await page.close() }
})

import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'
const base = 'http://127.0.0.1:4200', movieId = '9007199254740993'
let server, apiServer, browser
async function capture(page, name) { if (process.env.CINEMA_QA_DIR) await page.screenshot({ path: process.env.CINEMA_QA_DIR + '/' + name + '.png', fullPage: true }) }
before(async () => {
 server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4200', '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'demo', VITE_CINEMA_DATA_SOURCE: 'mock', CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/vite-stage2-4200' } })
 for (let i = 0; i < 100; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } if (server.exitCode !== null) throw new Error('test Vite exited'); await delay(100) }
 apiServer = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4201', '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'demo', VITE_CINEMA_DATA_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/vite-stage2-4201' } })
 for (let i = 0; i < 100; i++) { try { if ((await fetch('http://127.0.0.1:4201')).ok) break } catch { /* starting */ } if (apiServer.exitCode !== null) throw new Error('API test Vite exited'); await delay(100) }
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
  for (const slug of ['about', 'contact', 'guide', 'policies']) { await page.goto(base + '/info/' + slug); await page.locator('.info-main h1').waitFor() }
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
  await page.route('http://127.0.0.1:4201/api/**', route => { requests++; return route.abort() })
  await page.goto('http://127.0.0.1:4201/booking?movieId=x&showtimeId=y&date=z'); await page.getByRole('heading', { name: 'Chức năng chưa được nối API', exact: true }).waitFor(); assert.equal(requests, 0)
  await page.goto(base + '/news?mockState=empty'); await page.getByText('Chưa có bài viết nào.', { exact: true }).waitFor()
  await page.goto(base + '/news?mockState=error'); await page.getByRole('heading', { name: 'Chưa thể tải dữ liệu', exact: true }).waitFor(); await page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await page.getByRole('heading', { name: 'Chưa thể tải dữ liệu', exact: true }).waitFor()
  await page.goto(base + '/news?mockDelay=5000'); await page.getByText('Đang tải trải nghiệm của bạn…', { exact: true }).waitFor()
 } finally { await page.close() }
})

test('denied storage keeps demo recovery usable and route focus/title are restored', async () => {
 const { page, calls } = await pageFor()
 try {
  await page.addInitScript(() => Object.defineProperty(window, 'sessionStorage', { configurable: true, value: { getItem() { throw new Error('denied') }, setItem() { throw new Error('denied') }, removeItem() { throw new Error('denied') } } }))
  await page.goto(base + '/forgot-password'); await page.getByLabel('Email', { exact: true }).fill('demo@example.test'); await page.getByRole('button', { name: 'Gửi mã demo', exact: true }).click()
  await page.getByLabel('Mã OTP demo gồm 6 chữ số').fill('123456'); await page.getByRole('button', { name: 'Xác minh mã demo', exact: true }).click()
  await page.getByLabel('Mật khẩu mới', { exact: true }).fill('DemoOnly2026'); await page.getByLabel('Xác nhận mật khẩu mới', { exact: true }).fill('DemoOnly2026'); await page.getByRole('button', { name: 'Xác nhận mật khẩu mới', exact: true }).click(); await page.getByRole('heading', { name: 'Đã hoàn tất mô phỏng', exact: true }).waitFor()
  await page.goto(base + '/news'); await page.getByRole('heading', { name: 'Bên ngoài khung hình', exact: true }).waitFor(); await page.waitForFunction(() => document.title.includes('Bên ngoài khung hình'))
  assert.equal(await page.evaluate(() => document.activeElement?.tagName), 'H1'); assert.equal(calls(), 0)
 } finally { await page.close() }
})

test('Homepage manual video/gallery pause survives repeated auth overlays and direct booking before mount', async () => {
 const { page } = await pageFor()
 try {
  await page.emulateMedia({ reducedMotion: 'no-preference' }); await page.goto(base)
  await page.locator('#posterTrack .poster').first().waitFor()
  assert.equal(await page.locator('.cinema-atmosphere .video-room-glow').count(), 0, 'video tint must not wash over gallery/theater')
  assert.equal(await page.locator('.hero-media .video-room-glow').count(), 1)
  await page.locator('#pause').click(); await page.waitForFunction(() => document.querySelector('#heroVideo').paused)
  for (let i = 0; i < 3; i++) { await page.locator('[data-auth]').click(); await page.locator('.auth-dialog[open]').waitFor(); await page.keyboard.press('Escape'); await page.locator('.auth-dialog').waitFor({ state: 'detached' }); assert.ok(await page.locator('#heroVideo').evaluate(v => v.paused)) }
  await page.locator('#galleryMotion').click(); assert.equal(await page.locator('#galleryMotion').getAttribute('aria-pressed'), 'true')
  await page.locator('[data-auth]').focus(); await page.keyboard.press('Enter'); await page.locator('.auth-dialog[open]').waitFor(); await page.keyboard.press('Escape'); await page.locator('.auth-dialog').waitFor({ state: 'detached' }); assert.equal(await page.locator('#galleryMotion').getAttribute('aria-pressed'), 'true')
  await page.goto(base + '/?booking=1'); await page.locator('.quick-booking[open]').waitFor(); assert.ok(await page.locator('.hero video').evaluateAll(videos => videos.every(v => v.paused)))
  await page.keyboard.press('Escape'); await page.locator('.quick-booking').waitFor({ state: 'detached' }); assert.equal(await page.locator('#posterTrack').count(), 1)
 } finally { await page.close() }
})



test('readable storage with quota/write failure keeps recovery metadata in memory', async () => {
 const { page, calls } = await pageFor()
 try {
  await page.addInitScript(() => Object.defineProperty(window, 'sessionStorage', { configurable: true, value: { getItem() { return null }, setItem() { throw new Error('quota') }, removeItem() { throw new Error('quota') } } }))
  await page.goto(base + '/forgot-password'); await page.getByLabel('Email', { exact: true }).fill('demo@example.test'); await page.getByRole('button', { name: 'Gửi mã demo', exact: true }).click()
  await page.getByLabel('Mã OTP demo gồm 6 chữ số').fill('123456'); await page.getByRole('button', { name: 'Xác minh mã demo', exact: true }).click()
  await page.getByLabel('Mật khẩu mới', { exact: true }).fill('DemoOnly2026'); await page.getByLabel('Xác nhận mật khẩu mới', { exact: true }).fill('DemoOnly2026'); await page.getByRole('button', { name: 'Xác nhận mật khẩu mới', exact: true }).click(); await page.getByRole('heading', { name: 'Đã hoàn tất mô phỏng', exact: true }).waitFor()
  assert.equal(calls(), 0)
 } finally { await page.close() }
})

test('Homepage seat caption stays plain, readable and separate from real booking on desktop/mobile', async () => {
 for (const mobile of [false, true]) {
  const { page } = await pageFor(mobile)
  try {
   await page.goto(base + '/#experience')
   await page.locator('.experience-tabs [data-step="2"]').click()
   const seat = page.getByRole('button', { name: 'Ghế D1, VIP · Minh họa', exact: true })
   await page.waitForFunction(() => document.querySelector('[data-seat="21"]')?.disabled === false)
   await seat.press('Enter')
   await page.waitForFunction(() => document.querySelector('.seat-preview strong')?.textContent === 'Ghế D1 · VIP')
   assert.equal(await page.locator('.seat-preview > span').innerText(), 'Chỉ xem thử, chưa đặt ghế.')
   const style = await page.locator('.seat-preview').evaluate(el => { const css = getComputedStyle(el); return { background: css.backgroundColor, radius: css.borderRadius, bottom: el.getBoundingClientRect().bottom, sceneBottom: el.closest('.experience').getBoundingClientRect().bottom } })
   assert.equal(style.background, 'rgba(0, 0, 0, 0)'); assert.equal(style.radius, '0px')
   assert.ok(style.bottom <= style.sceneBottom, 'caption remains inside the pinned scene')
   await page.waitForFunction(() => document.querySelector('.experience')?.classList.contains('motion-visible'))
   const notice = await page.locator('.demo-notice').evaluate(el => el.getBoundingClientRect().toJSON())
   const tabs = await page.locator('.experience-tabs').evaluate(el => el.getBoundingClientRect().toJSON())
   assert.ok(notice.bottom <= tabs.top || notice.top >= tabs.bottom || notice.right <= tabs.left || notice.left >= tabs.right, 'demo marker must not cover scene navigation')
   assert.equal(new URL(page.url()).pathname, '/')
   await capture(page, mobile ? 'seat-caption-mobile' : 'seat-caption-desktop')
  } finally { await page.close() }
 }
})

test('Homepage and customer headers share primary destinations without replacing their desktop/mobile presentation', async () => {
 const expected = [
  { label: 'Phim', href: '/#films' }, { label: 'Lịch chiếu', href: '/showtimes' }, { label: 'Tin tức', href: '/news' },
  { label: 'Về rạp', href: '/info/about' }, { label: 'Đơn của tôi', href: '/orders' },
 ]
 for (const mobile of [false, true]) {
  const { page } = await pageFor(mobile)
  try {
   await page.goto(base)
   await page.locator('#posterTrack .poster').first().waitFor()
   if (mobile) await page.getByRole('button', { name: 'Mở menu điều hướng', exact: true }).click()
   const nav = page.getByRole('navigation', { name: mobile ? 'Menu thu gọn' : 'Điều hướng chính', exact: true })
   const links = await nav.locator('a').evaluateAll(items => items.map(a => ({ label: a.childNodes[0].textContent.trim(), href: a.getAttribute('href') })))
   assert.deepEqual(links, expected)
   assert.equal(await page.locator('header').count(), 1)
   await nav.getByRole('link', { name: 'Tin tức', exact: true }).click()
   await page.getByRole('heading', { name: 'Bên ngoài khung hình', exact: true }).waitFor()
   assert.equal(await page.locator('header.site-header--solid').count(), 1)
   if (mobile) await page.getByRole('button', { name: 'Mở menu điều hướng', exact: true }).click()
   const customer = page.getByRole('navigation', { name: mobile ? 'Menu thu gọn' : 'Điều hướng chính', exact: true })
   assert.deepEqual((await customer.locator('a').evaluateAll(items => items.slice(0, 5).map(a => ({ label: a.childNodes[0].textContent.trim(), href: a.getAttribute('href') })))), expected)
   await customer.getByRole('link', { name: 'Phim', exact: true }).click()
   await page.locator('#posterTrack .poster').first().waitFor()
   assert.equal(new URL(page.url()).hash, '#films')
   assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
  } finally { await page.close() }
 }
})

test('shared header shows the saved profile name on Home and other pages, then clears it on logout', async () => {
 const { page, calls } = await pageFor()
 try {
  await page.goto(base + '/login?returnTo=%2Faccount'); await login(page)
  await page.getByLabel('Họ tên demo', { exact: true }).fill('Nguyễn Minh Anh')
  await page.getByRole('button', { name: 'Lưu hồ sơ demo', exact: true }).click()
  await page.getByRole('link', { name: 'Tài khoản của Nguyễn Minh Anh', exact: true }).waitFor()
  const solid = await page.locator('header').evaluate(el => ({ background: getComputedStyle(el).backgroundColor, font: getComputedStyle(el.querySelector('.logo')).fontFamily }))
  assert.equal(solid.background, 'rgb(241, 239, 231)')
  await page.locator('header .logo').click(); await page.locator('#posterTrack .poster').first().waitFor()
  await page.getByRole('link', { name: 'Tài khoản của Nguyễn Minh Anh', exact: true }).waitFor()
  assert.equal(await page.locator('header .header-avatar svg').count(), 1)
  assert.equal(await page.locator('header').evaluate(el => getComputedStyle(el.querySelector('.logo')).fontFamily), solid.font)
  assert.equal(await page.locator('header .small').count(), 0, 'signed-in header replaces the login/account CTA')
  await page.reload(); await page.getByRole('link', { name: 'Tài khoản của Nguyễn Minh Anh', exact: true }).waitFor()
  await page.getByRole('button', { name: 'Đăng xuất demo', exact: true }).click()
  await page.getByRole('button', { name: 'Đăng nhập ↗', exact: true }).waitFor()
  assert.equal(await page.locator('.header-account').count(), 0)
  assert.equal(await page.evaluate(() => sessionStorage.getItem('cinema.demo.session.v1')), null)
  assert.equal(calls(), 0)
 } finally { await page.close() }
})

test('shared signed-in header stays usable with long names at mobile/tablet/desktop sizes', async () => {
 for (const width of [360, 390, 768, 1280, 1920]) {
  const { page } = await pageFor()
  try {
   await page.setViewportSize({ width, height: 844 })
   await page.addInitScript(() => {
    sessionStorage.setItem('cinema.demo.session.v1', JSON.stringify({ kind: 'demo', displayName: 'Khách demo' }))
    sessionStorage.setItem('cinema.demo.customer.v2', JSON.stringify({ holds: {}, orders: [], profile: { name: 'Nguyễn Minh Anh với tên hiển thị dài', phone: '', birthday: '' }, welcomeRead: false }))
   })
   for (const route of ['/', '/news']) {
    await page.goto(base + route); await page.getByRole('link', { name: 'Tài khoản của Nguyễn Minh Anh với tên hiển thị dài', exact: true }).waitFor()
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
    const overlap = await page.locator('header').evaluate(header => { const nav = header.querySelector('nav'), actions = header.querySelector('.header-actions'); const a = nav.getBoundingClientRect(), b = actions.getBoundingClientRect(); return a.width > 0 && a.right > b.left })
    assert.equal(overlap, false, `${width} ${route}: navigation must not overlap account actions`)
    if (width <= 1100) {
     await page.getByRole('button', { name: 'Mở menu điều hướng', exact: true }).click()
     try { await page.getByRole('navigation', { name: 'Menu thu gọn', exact: true }).getByRole('link', { name: 'Đơn của tôi', exact: true }).waitFor({ timeout: 5000 }) }
     catch { throw new Error(`${width} ${route}: menu state ${JSON.stringify(await page.locator('header').evaluate(el => ({ className: el.className, expanded: el.querySelector('.header-menu')?.getAttribute('aria-expanded'), inert: el.querySelector('.header-dropdown')?.inert })))}`) }
     await page.keyboard.press('Escape')
     assert.equal(await page.getByRole('button', { name: 'Mở menu điều hướng', exact: true }).getAttribute('aria-expanded'), 'false')
    }
    await capture(page, `shared-header-${route === '/' ? 'home' : 'solid'}-${width}`)
   }
  } finally { await page.close() }
 }
})

test('cinema week shows the whole day and keeps exact movie/showtime/date through guest login', async () => {
 const { page, calls } = await pageFor()
 const date = offset => new Date(Date.now()+offset*86400000).toLocaleDateString('en-CA',{timeZone:'Asia/Ho_Chi_Minh'})
 try {
  await page.goto(base+'/showtimes')
  await page.getByRole('heading',{name:'Lịch chiếu tại Cinema',exact:true}).waitFor()
  assert.deepEqual(await page.locator('.cinema-week button>span').allTextContents(),['Thứ Hai','Thứ Ba','Thứ Tư','Thứ Năm','Thứ Sáu','Thứ Bảy','Chủ nhật'])
  const tomorrow = date(1), formatted = `${tomorrow.slice(8)}/${tomorrow.slice(5,7)}/${tomorrow.slice(0,4)}`
  const tomorrowButton = page.getByRole('group',{name:'Chọn ngày chiếu',exact:true}).getByRole('button',{name:new RegExp(formatted)})
  if (!await tomorrowButton.count()) await page.getByRole('button',{name:'Tuần sau',exact:true}).click()
  await tomorrowButton.click(); await page.waitForURL(url=>url.searchParams.get('date')===tomorrow)
  await page.locator('.cinema-film').first().waitFor()
  assert.equal(await page.locator('.cinema-film').count(),6)
  assert.equal(await page.locator('a.cinema-showtime').count(),18)
  const slot = page.locator(`.cinema-film:has(a[href="/movies/${movieId}"]) a.cinema-showtime`).first()
  const href = await slot.getAttribute('href'), expected=new URL(href,base)
  assert.equal(expected.searchParams.get('movieId'),movieId)
  assert.equal(expected.searchParams.get('date'),date(1))
  await slot.click()
  await page.getByRole('link',{name:'Đăng nhập demo để tiếp tục',exact:true}).click(); await login(page)
  await page.getByRole('heading',{name:'Khoảng riêng của bạn.',exact:true}).waitFor()
  assert.equal(new URL(page.url()).searchParams.get('showtimeId'),expected.searchParams.get('showtimeId'))
  assert.equal(new URL(page.url()).searchParams.get('movieId'),movieId)
  await page.goto(base+'/showtimes?date='+date(2)); await page.locator('.cinema-film').first().waitFor()
  assert.equal(await page.locator('button.cinema-showtime:disabled').count(),18)
  await page.goto(base+'/showtimes?date='+date(3)); await page.getByText('Chưa mở bán',{exact:true}).waitFor()
  assert.equal(await page.locator('a.cinema-showtime').count(),0)
  await page.goto(base+'/showtimes?date='+date(4)); await page.getByRole('heading',{name:'Chưa có lịch chiếu cho ngày này',exact:true}).waitFor()
  await page.getByRole('button',{name:'Tuần sau',exact:true}).click(); await page.reload()
  await page.getByRole('heading',{name:'Chưa có lịch chiếu cho ngày này',exact:true}).waitFor()
  await page.goBack(); assert.equal(new URL(page.url()).searchParams.get('date'),date(4))
  assert.equal(calls(),0)
 } finally { await page.close() }
})

test('cinema schedule loading/error/empty, mobile calendar and shared client footers remain usable', async () => {
 const {page}=await pageFor(true)
 try {
  await page.setViewportSize({width:360,height:800})
  await page.goto(base+'/showtimes?mockDelay=5000');await page.getByText('Đang tải lịch chiếu của rạp…',{exact:true}).waitFor()
  await page.goto(base+'/showtimes?mockState=error');await page.getByRole('heading',{name:'Chưa tải được lịch chiếu',exact:true}).waitFor()
  await page.getByRole('button',{name:'Thử lại lịch chiếu',exact:true}).click();await page.getByRole('heading',{name:'Chưa tải được lịch chiếu',exact:true}).waitFor()
  await page.goto(base+'/showtimes?mockState=empty');await page.getByRole('heading',{name:'Chưa có lịch chiếu cho ngày này',exact:true}).waitFor()
  await page.goto(base+'/showtimes?date=bad');await page.getByText('Ngày trong đường dẫn không hợp lệ. Đang hiển thị lịch hôm nay.',{exact:true}).waitFor()
  await page.locator('.cinema-film').first().waitFor()
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false)
  assert.equal(await page.locator('.cinema-week button').count(),7)
  const backgrounds=[], footerTexts=[], footerLinks=[]
  for(const route of ['/','/news','/movies/'+movieId,'/showtimes','/login','/missing-route']){
   await page.goto(base+route);await page.locator('footer').waitFor()
   assert.equal(await page.locator('footer').count(),1)
   backgrounds.push(await page.locator('footer').evaluate(el=>getComputedStyle(el).backgroundColor))
   footerTexts.push(await page.locator('footer').innerText())
   footerLinks.push(await page.locator('footer .footer-grid a').evaluateAll(items=>items.map(a=>a.getAttribute('href'))))
  }
  assert.ok(backgrounds.every(bg=>bg==='rgb(7, 16, 25)'),JSON.stringify(backgrounds))
  assert.ok(footerTexts.every(text=>text===footerTexts[0]),'all routes render the Homepage footer content')
  assert.ok(footerLinks.every(links=>JSON.stringify(links)===JSON.stringify(footerLinks[0])),'all routes share footer destinations')
  await page.goto(base+'/showtimes');await page.locator('.cinema-film').first().waitFor();await capture(page,'cinema-schedule-mobile')
 } finally {await page.close()}
})

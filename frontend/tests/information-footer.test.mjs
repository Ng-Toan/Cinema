import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'

const port = process.env.CINEMA_INFO_TEST_PORT || '4266'
const base = 'http://127.0.0.1:' + port
const address = '450-451 Đ. Lê Văn Việt, Tăng Nhơn Phú, Hồ Chí Minh, Việt Nam'
const user = { accountId: '101', fullName: 'Khách Cinema', email: 'fixture@example.test', role: 'CUSTOMER', hasPassword: true, googleLinked: false, emailVerified: true, avatarUrl: null, phone: null, dateOfBirth: null, profileVersion: 1 }
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', port, '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/information-' + port } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function open({ width = 1440, offline = false, anonymous = false } = {}) {
  const context = await browser.newContext({ viewport: { width, height: 1000 }, reducedMotion: 'reduce' })
  const calls = []
  await context.route('**/api/**', route => {
    const p = new URL(route.request().url()).pathname
    if (!p.startsWith('/api/')) return route.continue()
    calls.push(p)
    if (offline) return route.abort()
    if (p === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture', headerName: 'X-XSRF-TOKEN' } })
    if (p === '/api/auth/refresh') return route.fulfill(anonymous ? { status: 401, json: {} } : { json: { accessToken: 'fixture', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture', user } })
    if (p === '/api/auth/google/capability') return route.fulfill({ json: { enabled: false } })
    if (p === '/api/auth/account') return route.fulfill({ json: user })
    if (p === '/api/orders') return route.fulfill({ json: { items: [], total: 0, page: 0, size: 8, tab: 'ALL' } })
    if (p === '/api/orders/42') return route.fulfill({ json: { id: '42', title: 'Phim fixture', startAt: '2026-11-12T11:00:00Z', state: 'CONFIRMED', canCancel: false, canPay: false, paymentEnabled: false, automaticProcessingEnabled: false, ticketTotal: 80000, foodTotal: 0, total: 80000, tickets: [], refundState: null, cancellation: null, presentation: { info: { id: '42', title: 'Phim fixture', posterUrl: null, room: 'Phòng 01', startAt: '2026-11-12T11:00:00Z', bookingStatus: 'CONFIRMED', paymentStatus: 'SUCCEEDED' }, seats: [{ code: 'A1', type: 'Thường', price: 80000 }], foods: [], ticketCount: 1, places: 1, showStarted: false, electronicTicket: { code: 'CN-FIXTURE', payload: 'CINEMA\nMa ve: CN-FIXTURE' } } } })
    return route.fulfill({ status: 404, json: {} })
  })
  const page = await context.newPage(); page.setDefaultTimeout(15000)
  return { context, page, calls }
}
async function shot(page, name) {
  if (!process.env.CINEMA_INFO_QA_DIR) return
  await mkdir(process.env.CINEMA_INFO_QA_DIR, { recursive: true })
  const scroll = await page.evaluate(() => scrollY)
  for (const img of await page.locator('.info-main img').all()) {
    await img.scrollIntoViewIfNeeded()
    await img.evaluate(el => el.decode())
    assert.ok(await img.evaluate(el => el.naturalWidth > 0))
  }
  await page.evaluate(y => window.scrollTo(0, y), scroll)
  await page.screenshot({ path: `${process.env.CINEMA_INFO_QA_DIR}/${name}.png`, fullPage: true })
}
async function footer(page) {
  await page.locator('.cinema-site-footer').waitFor()
  assert.equal(await page.locator('main').count(), 1)
  assert.equal(await page.locator('footer').count(), 1)
  assert.equal(await page.locator('footer a[href="#"]').count(), 0)
  assert.equal(await page.locator('footer a[href="tel:+84586717119"]').count(), 1)
  assert.equal(await page.locator('footer a[href="mailto:ngtoan8906@gmail.com"]').count(), 1)
  const maps = new URL(await page.locator('.footer-directions').getAttribute('href'))
  assert.equal(maps.hostname, 'www.google.com'); assert.equal(maps.searchParams.get('query'), address)
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1)
  if (overflow) await shot(page, 'overflow-' + new URL(page.url()).pathname.replaceAll('/', '-') + '-' + page.viewportSize().width)
  assert.equal(overflow, false, JSON.stringify(await page.evaluate(() => [...document.querySelectorAll('main *,footer *')].filter(el => el.getBoundingClientRect().right > innerWidth + 1).slice(0,8).map(el => ({ tag: el.tagName, cls: el.className, right: el.getBoundingClientRect().right })))) )
  await page.locator('footer').getByText(`© ${new Date().getFullYear()} Cinema. Bảo lưu mọi quyền.`, { exact: true }).waitFor()
}

for (const width of [1440, 768, 390]) test(`static information stays readable with backend unavailable (${width})`, async () => {
  const { page, context, calls } = await open({ width, offline: true })
  const errors = []; page.on('pageerror', error => errors.push(error.message))
  try {
    for (const slug of ['about', 'contact', 'guide', 'policies']) {
      await page.goto(base + '/info/' + slug, { waitUntil: 'domcontentloaded' })
      await page.locator('.info-main h1').waitFor(); await footer(page)
      assert.equal(await page.getByText(/Thông tin minh họa|dữ liệu phục vụ trình diễn UI|Chức năng chưa được nối API/).count(), 0)
      if (slug === 'about') await page.waitForFunction(() => document.querySelector('.info-hero img')?.naturalWidth > 0)
      if (slug === 'contact') {
        assert.equal(await page.locator('main form').count(), 0)
        assert.ok((await page.locator('main .info-contact-details').innerText()).includes('09:00–01:00 hôm sau, hằng ngày'))
      }
      if (slug === 'guide') await page.getByText(/Quét bằng ứng dụng ngoài chỉ đọc text/).waitFor()
      if (slug === 'policies') await page.getByText(/không cần quản trị viên duyệt/).waitFor()
      await shot(page, `${slug}-${width}`)
    }
    assert.ok(calls.every(p => p.startsWith('/api/auth/')), JSON.stringify(calls))
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

for (const width of [1440, 390]) test(`one shared footer across client layouts and auth (${width})`, async () => {
  const { page, context } = await open({ width })
  try {
    for (const route of ['/', '/#films', '/movies/9007199254740993', '/showtimes', '/news', '/orders', '/orders/42', '/account', '/login', '/register', '/forgot-password', '/reset-password']) {
      await page.goto(base + route, { waitUntil: 'domcontentloaded' }); await page.locator('main').first().waitFor()
      if (route.startsWith('/movies/')) await page.locator('.movie-intro').waitFor()
      await footer(page)
      if (route === '/') {
        await page.locator('.cinema-site-footer').scrollIntoViewIfNeeded()
        await shot(page, `homepage-footer-${width}`)
        await page.getByRole('button', { name: 'Trở lại đầu trang' }).click()
        await page.waitForFunction(() => scrollY < 20)
      }
    }
  } finally { await context.close() }
})

test('auth modal retains a single background footer and static navigation works', async () => {
  const { page, context } = await open({ anonymous: true })
  try {
    await page.goto(base + '/info/contact', { waitUntil: 'domcontentloaded' })
    await page.locator('.cinema-site-header a.small').click()
    await page.locator('.auth-dialog[open]').waitFor()
    assert.equal(await page.locator('.auth-dialog footer').count(), 0)
    assert.equal(await page.locator('footer').count(), 1)
    await page.getByRole('button', { name: 'Đóng tài khoản' }).click()
    await page.locator('.info-main h1').waitFor()
    await page.locator('.info-side-nav').getByRole('link', { name: 'Chính sách', exact: true }).click()
    await page.waitForURL('**/info/policies')
    await footer(page)
  } finally { await context.close() }
})

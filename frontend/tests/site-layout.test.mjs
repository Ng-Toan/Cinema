import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import { chromium } from 'playwright'

const base = 'http://127.0.0.1:4230', movie = '9007199254740993'
let browser, server
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4230', '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_DATA_SOURCE: 'mock', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/layout-4230' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })

async function fixture({ active = true, role = 'CUSTOMER', mobile = false, motion = 'reduce' } = {}) {
  const context = await browser.newContext({ viewport: mobile ? { width: 390, height: 844 } : { width: 1920, height: 1080 }, reducedMotion: motion })
  let user = { accountId: '101', fullName: 'Khách Cinema', email: 'layout@example.test', role, hasPassword: true, googleLinked: false, emailVerified: true, avatarUrl: null, phone: null, dateOfBirth: null, profileVersion: 1 }
  await context.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname
    if (!path.startsWith('/api/')) return route.continue()
    if (path.endsWith('/csrf')) return route.fulfill({ json: { token: 'test-csrf', headerName: 'X-XSRF-TOKEN' } })
    if (path.endsWith('/refresh')) return route.fulfill({ status: active ? 200 : 401, json: active ? { accessToken: 'layout-test', expiresAt: new Date(Date.now() + 900000).toISOString(), user, sessionFamily: 'layout-family' } : {} })
    if (path.endsWith('/logout')) { active = false; return route.fulfill({ status: 204 }) }
    if (path === '/api/notifications/summary') return route.fulfill({ json: { unread: 0, throughId: '0' } })
    if (path === '/api/notifications') return route.fulfill({ json: { items: [], total: 0, unread: 0, throughId: '0', page: 0, size: 10 } })
    if (path.endsWith('/capability')) return route.fulfill({ json: { enabled: true } })
    if (path === '/api/news') return route.fulfill({ json: { featured: [], items: [], total: 0, page: 0, size: 6 } })
    if (path === '/api/news/unknown') return route.fulfill({ status: 404, json: { code: 'news_not_found' } })
    if (path === '/api/auth/account') {
      if (route.request().method() === 'PATCH') user = { ...user, ...route.request().postDataJSON(), profileVersion: 2 }
      return route.fulfill({ json: user })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  const page = await context.newPage(), errors = []
  page.on('pageerror', error => errors.push(error.message))
  page.on('console', message => {
    // Anonymous restoration deliberately receives 401; keep every other console error.
    const expectedAnonymous = message.text().includes('status of 401') && new URL(message.location().url || base).pathname === '/api/auth/refresh'
    const expectedMissingNews = message.text().includes('status of 404') && new URL(message.location().url || base).pathname === '/api/news/unknown'
    if (message.type() === 'error' && !expectedAnonymous && !expectedMissingNews) errors.push(new URL(page.url()).pathname + ': ' + message.text())
  })
  return { context, page, errors }
}
async function chrome(page, home = false) {
  await page.locator(home ? '.site-header--home' : '.site-header--solid').waitFor()
  await page.locator('main').first().waitFor()
  assert.equal(await page.locator('main').count(), 1)
  assert.equal(await page.locator('.cinema-site-header').count(), 1)
  assert.equal(await page.locator('.cinema-site-footer').count(), 1)
  assert.equal(await page.locator('.site-header--home').count(), Number(home))
  assert.equal(await page.locator('.site-header--solid').count(), Number(!home))
}
async function shot(page, name) {
  if (!process.env.CINEMA_LAYOUT_QA_DIR) return
  await mkdir(process.env.CINEMA_LAYOUT_QA_DIR, { recursive: true })
  await page.screenshot({ path: `${process.env.CINEMA_LAYOUT_QA_DIR}/${name}.png`, fullPage: name.startsWith('profile') })
}

test('all client routes share exactly one header/footer and one main; admin including unknown paths stays separate', async () => {
  const { context, page, errors } = await fixture()
  try {
    for (const path of ['/', `/movies/${movie}`, '/showtimes', '/booking', '/payment/unknown', '/orders', '/orders/unknown', '/account', '/notifications', '/news', '/news/unknown', '/info/about', '/missing-client-page', '/login', '/register', '/forgot-password', '/reset-password']) {
      await page.goto(base + path); await chrome(page, path === '/')
      if (path.startsWith('/movies/')) await page.locator('.movie-intro h1').waitFor()
    }
    await context.close()
    const admin = await fixture({ role: 'ADMIN' })
    for (const path of ['/admin', '/admin/missing-page']) {
      const page = admin.page
      await page.goto(base + path); await page.locator('.cinema-admin').waitFor()
      assert.equal(await page.locator('.cinema-site-header,.cinema-site-footer,.site-layout').count(), 0)
    }
    await admin.context.close()
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

for (const mobile of [false, true]) test(`browser navigation, profile tabs/draft/name/logout and homepage cleanup (${mobile ? 'mobile' : 'desktop'})`, async () => {
  const { context, page, errors } = await fixture({ mobile })
  try {
    await page.goto(base); await chrome(page, true)
    await page.locator('#posterTrack .poster').first().waitFor()
    await shot(page, mobile ? 'home-mobile' : 'home-desktop')
    await page.locator('.cinema-site-header').evaluate(node => { node.dataset.layoutSentinel = 'retained' })
    for (let i = 0; i < 2; i++) {
      await page.evaluate(() => window.scrollTo(0, 700)); await page.waitForTimeout(100)
      await page.getByRole('link', { name: 'Xem phim Thanh Gươm Diệt Quỷ: Vô Hạn Thành', exact: true }).click()
      await chrome(page)
      assert.equal(await page.locator('.cinema-site-header').getAttribute('data-layout-sentinel'), 'retained')
      assert.equal(await page.locator('.site-header--solid.is-hidden,.site-header--solid.is-scrolled').count(), 0)
      assert.equal(await page.evaluate(() => document.documentElement.dataset.scrollEngine ?? null), null)
      await page.goBack(); await chrome(page, true); await page.locator('#posterTrack .poster').first().waitFor()
    }
    await page.locator('.cinema-site-header a[href="/showtimes"]').first().evaluate(node => node.click()); await chrome(page)
    await page.locator('.header-account').click(); await chrome(page)
    await page.getByRole('tab', { name: 'Bảo mật', exact: true }).click(); await page.getByRole('heading', { name: 'Đổi mật khẩu', exact: true }).waitFor()
    await page.getByRole('tab', { name: 'Liên kết tài khoản', exact: true }).click()
    await page.getByRole('tab', { name: 'Thông tin cá nhân', exact: true }).click()
    await page.getByLabel('Họ và tên', { exact: true }).fill('Tên đã cập nhật')
    await page.getByRole('button', { name: 'Lưu thay đổi', exact: true }).click()
    await page.getByRole('status').filter({ hasText: 'Đã lưu thông tin cá nhân.' }).waitFor()
    assert.equal(await page.locator('.header-name').textContent(), 'Tên đã cập nhật')
    await page.evaluate(() => window.scrollTo(0, 0))
    await shot(page, mobile ? 'profile-mobile' : 'profile-desktop')
    const footer = await page.locator('.cinema-site-footer').boundingBox()
    assert.ok(footer.y + footer.height >= page.viewportSize().height - 1)
    await page.locator('.cinema-site-header .logo').click(); await chrome(page, true)
    assert.equal(await page.locator('.header-name').textContent(), 'Tên đã cập nhật')
    await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click()
    await page.getByRole('button', { name: 'Đăng nhập ↗', exact: true }).waitFor()
    assert.equal(await page.locator('.header-avatar').count(), 0)
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

test('homepage scroll header hides down, reveals up, and Lenis/header effects leave standard pages clean', async () => {
  const { context, page, errors } = await fixture({ motion: 'no-preference' })
  try {
    await page.goto(base); await chrome(page, true)
    await page.waitForFunction(() => document.documentElement.dataset.scrollEngine === 'lenis')
    await page.evaluate(() => { document.activeElement?.blur(); window.scrollTo(0, 800) })
    await page.locator('.site-header--home.is-scrolled.is-hidden').waitFor({ state: 'attached' })
    await page.evaluate(() => window.scrollTo(0, 650))
    await page.waitForFunction(() => !document.querySelector('.site-header--home').classList.contains('is-hidden'))
    await shot(page, 'home-scrolled-desktop')
    await page.getByRole('button', { name: 'Mở menu điều hướng', exact: true }).click()
    assert.equal(await page.locator('.site-header--home.is-scrolled.menu-open').count(), 1, 'opening the menu must preserve the floating header')
    await page.locator('.header-dropdown a[href="/showtimes"]').click()
    await chrome(page)
    assert.equal(await page.evaluate(() => document.documentElement.dataset.scrollEngine ?? null), null)
    await page.mouse.wheel(0, 400); await page.waitForTimeout(150)
    assert.equal(await page.locator('.site-header--solid.is-scrolled,.site-header--solid.is-hidden').count(), 0)
    await page.goBack(); await chrome(page, true)
    await page.waitForFunction(() => document.documentElement.dataset.scrollEngine === 'lenis')
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

test('homepage auth modal keeps displayed route, header identity, draft and focus; direct auth uses standard layout', async () => {
  const { context, page, errors } = await fixture({ active: false })
  try {
    await page.goto(base); await chrome(page, true)
    const opener = page.getByRole('button', { name: 'Đăng nhập ↗', exact: true })
    await opener.click(); await page.locator('.auth-dialog[open]').waitFor(); await chrome(page, true)
    assert.equal(await page.locator('.auth-dialog .cinema-site-header,.auth-dialog .cinema-site-footer,.auth-dialog main').count(), 0)
    await page.keyboard.press('Escape'); await page.locator('.auth-dialog').waitFor({ state: 'detached' })
    assert.equal(await opener.evaluate(node => node === document.activeElement), true)
    await chrome(page, true)
    assert.notEqual(await page.evaluate(() => getComputedStyle(document.body).overflow), 'hidden')
    await page.goto(base + '/login'); await chrome(page)
    await page.goto(base + '/account'); await page.waitForURL('**/login?**'); await chrome(page)
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

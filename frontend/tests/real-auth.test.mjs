import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
const base = 'http://127.0.0.1:4210', path = '/src/features/auth/realSession.ts'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4210', '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/auth-4210' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* expected unavailable response */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function setup(role = 'CUSTOMER') {
  const context = await browser.newContext(), calls = { refresh: 0, logout: 0, private: 0 }
  let active = false, outage = false, token = 0
  const user = { accountId: '9007199254740993', fullName: 'Nguyễn An', email: 'an@example.test', role }
  const credentials = () => ({ accessToken: 'memory-token-' + (++token), expiresAt: new Date(Date.now() + 900000).toISOString(), user })
  await context.route('**/api/**', async route => {
    const url = new URL(route.request().url()).pathname
    if (!url.startsWith('/api/')) return route.continue()
    if (url.endsWith('/csrf')) return route.fulfill({ json: { headerName: 'X-XSRF-TOKEN', token: 'test-csrf' } })
    if (url.endsWith('/refresh')) { calls.refresh++; await delay(80); return route.fulfill({ status: outage ? 503 : active ? 200 : 401, json: active && !outage ? credentials() : {} }) }
    if (url.endsWith('/login')) { if (route.request().postDataJSON().password === 'wrongpass') return route.fulfill({ status: 401, json: { message: 'Không thể xác thực.' } }); active = true; return route.fulfill({ json: credentials() }) }
    if (url.endsWith('/private')) { calls.private++; const authorized = route.request().headers().authorization === 'Bearer memory-token-' + token; await delay(100); return route.fulfill({ status: authorized ? 200 : 401, json: {} }) }
    if (url.endsWith('/logout')) { calls.logout++; if (outage) return route.fulfill({ status: 503, json: {} }); active = false; return route.fulfill({ status: 204 }) }
    return route.fulfill({ status: 403, json: {} })
  })
  const page = await context.newPage(); await page.goto(base + '/login'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).waitFor(); await delay(150)
  return { context, page, calls, expire() { token++ }, setOutage(value) { outage = value }, setRole(value) { user.role = value } }
}
async function login(page) { await page.evaluate(async path => (await import(path)).loginSession('an@example.test', 'Password12345'), path) }
test('successful login remembers only the server email after logout and reload; failed login cannot replace it', async () => {
  const { context, page } = await setup()
  try {
    await login(page)
    await page.evaluate(async path => (await import(path)).logoutSession(), path)
    await page.reload()
    await page.locator('#auth-email').waitFor()
    assert.equal(await page.locator('#auth-email').inputValue(), 'an@example.test')
    assert.equal(await page.locator('#auth-password').inputValue(), '')
    await page.locator('#auth-email').fill('wrong@example.test')
    await page.locator('#auth-password').fill('wrongpass')
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.getByRole('alert').filter({ hasText: 'Không thể xác thực' }).waitFor()
    await page.reload()
    await page.locator('#auth-email').waitFor()
    assert.equal(await page.locator('#auth-email').inputValue(), 'an@example.test')
    assert.equal(await page.locator('#auth-password').inputValue(), '')
    assert.equal(await page.evaluate(() => localStorage.getItem('cinema.auth.last-email.api.v1')), 'an@example.test')
  } finally { await context.close() }
})
test('real form errors, reload, memory-only credentials and cross-tab logout', async () => {
  const { context, page, calls } = await setup()
  try {
    await page.locator('#auth-email').fill('an@example.test'); await page.locator('#auth-password').fill('wrongpass')
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click(); await page.getByRole('alert').filter({ hasText: 'Không thể xác thực' }).waitFor()
    await page.locator('#auth-password').fill('Password12345'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.getByRole('link', { name: 'Tài khoản của Nguyễn An' }).waitFor()
    assert.equal(await page.evaluate(() => [...Object.values(localStorage), ...Object.values(sessionStorage)].some(x => x.includes('memory-token'))), false)
    await page.reload(); await page.getByRole('link', { name: 'Tài khoản của Nguyễn An' }).waitFor()
    const second = await context.newPage(); await second.goto(base + '/account'); await second.getByRole('heading', { name: 'Nguyễn An', exact: true }).waitFor()
    await Promise.all([
      page.waitForResponse(response => new URL(response.url()).pathname === '/api/auth/logout' && response.status() === 204),
      page.getByRole('button', { name: 'Đăng xuất', exact: true }).click(),
    ]); await second.getByRole('button', { name: 'Đăng nhập', exact: true }).waitFor()
    assert.equal(calls.logout, 1)
  } finally { await context.close() }
})
test('single flight, recoverable outage and stale refresh after logout', async () => {
  const { context, page, calls, setOutage } = await setup()
  try {
    await login(page); const before = calls.refresh
    await page.evaluate(async path => { const auth = await import(path); await Promise.all(Array.from({ length: 8 }, () => auth.refreshSession(true))) }, path)
    assert.equal(calls.refresh - before, 1)
    setOutage(true); await page.evaluate(async path => { try { await (await import(path)).refreshSession(true) } catch { /* expected unavailable response */ } }, path)
    await page.goto(base + '/orders'); await page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor()
    setOutage(false); await page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await page.getByRole('link', { name: 'Tài khoản của Nguyễn An' }).waitFor()
    await page.evaluate(async path => { const auth = await import(path); const refreshing = auth.refreshSession(true).catch(() => {}); await auth.logoutSession(); await refreshing }, path)
    assert.equal(await page.evaluate(async path => (await import(path)).getAccessToken(), path), undefined)
    await login(page); setOutage(true)
    await page.evaluate(async path => { try { await (await import(path)).logoutSession() } catch { /* expected server outage */ } }, path)
    await page.getByRole('button', { name: 'Thử đăng xuất lại', exact: true }).waitFor()
    setOutage(false); await page.getByRole('button', { name: 'Thử đăng xuất lại', exact: true }).click()
    await page.getByRole('button', { name: 'Thử đăng xuất lại', exact: true }).waitFor({ state: 'hidden' })
  } finally { await context.close() }
})
test('live role controls admin even with demo admin data and demo session storage', async () => {
  for (const role of ['CUSTOMER', 'ADMIN']) {
    const { context, page } = await setup(role)
    try {
      await login(page); await page.evaluate(() => sessionStorage.setItem('cinema.demo.session.v1', '{"kind":"demo"}')); await page.goto(base + '/admin')
      if (role === 'CUSTOMER') { await page.waitForURL(base + '/'); assert.equal(await page.locator('.cinema-admin').count(), 0) }
      else await page.locator('.cinema-admin main h1').waitFor()
    } finally { await context.close() }
  }
})





test('HTTP client coalesces expired requests, never refreshes 403 and rejects response after logout', async () => {
  const { context, page, calls, expire } = await setup()
  try {
    await login(page)
    // Rotate the server-side test token without notifying the browser, simulating expiry.
    expire()
    const before = calls.refresh
    await page.evaluate(async () => {
      const { apiClient } = await import('/src/shared/api/client.ts')
      await Promise.all(Array.from({ length: 8 }, () => apiClient.get('/api/private')))
    })
    assert.equal(calls.refresh - before, 1)
    assert.equal(calls.private, 16)
    const count = calls.refresh
    await page.evaluate(async () => { const { apiClient } = await import('/src/shared/api/client.ts'); try { await apiClient.get('/api/forbidden') } catch { /* expected 403 */ } })
    assert.equal(calls.refresh, count)
    const rejected = await page.evaluate(async path => {
      const auth = await import(path), { apiClient } = await import('/src/shared/api/client.ts')
      const request = apiClient.get('/api/private').then(() => false, () => true)
      await new Promise(resolve => setTimeout(resolve, 15)); await auth.logoutSession()
      return request
    }, path)
    assert.equal(rejected, true)
  } finally { await context.close() }
})
test('two tabs serialize refresh and customer returnTo cannot open admin or external sites', async () => {
  const { context, page, calls } = await setup()
  try {
    await login(page)
    const second = await context.newPage(); await second.goto(base + '/account'); await second.getByRole('heading', { name: 'Nguyễn An', exact: true }).waitFor()
    const before = calls.refresh
    await Promise.all([page, second].map(tab => tab.evaluate(async path => (await import(path)).refreshSession(true), path)))
    assert.ok(calls.refresh - before <= 2)
    await page.goto(base + '/login?returnTo=%2Fadmin')
    await page.locator('#auth-email').fill('an@example.test'); await page.locator('#auth-password').fill('Password12345'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.waitForURL(base + '/'); await page.getByRole('link', { name: 'Tài khoản của Nguyễn An' }).waitFor(); assert.equal(new URL(page.url()).pathname, '/')
    await page.goto(base + '/login?returnTo=https%3A%2F%2Fexample.com')
    await page.locator('#auth-email').fill('an@example.test'); await page.locator('#auth-password').fill('Password12345'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.waitForURL(base + '/'); await page.getByRole('link', { name: 'Tài khoản của Nguyễn An' }).waitFor(); assert.equal(new URL(page.url()).origin, base)
  } finally { await context.close() }
})

test('reload restores private routes without a custom waiting page or private content flash', async () => {
  const { context, page } = await setup()
  try {
    await login(page)
    let release
    const waiting = new Promise(resolve => { release = resolve })
    await page.route('**/api/auth/refresh', async route => { await waiting; await route.fallback() })
    await page.goto(base + '/account')
    await delay(300)
    const text = await page.locator('body').innerText()
    assert.equal(text.includes('Đang khôi phục phiên'), false)
    assert.equal(text.includes('Đang mở Cinema'), false)
    assert.equal(text.includes('Nguyễn An'), false)
    const background = await page.evaluate(() => ({
      html: getComputedStyle(document.documentElement).backgroundColor,
      body: getComputedStyle(document.body).backgroundColor,
    }))
    assert.equal(background.html, 'rgba(0, 0, 0, 0)')
    assert.equal(background.body, 'rgba(0, 0, 0, 0)')
    release()
    await page.getByRole('heading', { name: 'Nguyễn An', exact: true }).waitFor()
    assert.equal(await page.evaluate(() => getComputedStyle(document.documentElement).backgroundColor), 'rgb(241, 239, 231)')
  } finally { await context.close() }
})

test('Admin password login ignores customer returnTo; restored Admin never mounts customer routes and can sign out', async () => {
  const { context, page } = await setup('ADMIN')
  try {
    await page.goto(base + '/login?returnTo=%2Fbooking%3FshowtimeId%3D123')
    await page.getByLabel('Email', { exact: true }).fill('an@example.test')
    await page.getByLabel('Mật khẩu', { exact: true }).fill('Password12345')
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.waitForURL(base + '/admin'); await page.locator('.cinema-admin').waitFor()
    await context.addInitScript(() => {
      window.__customerPaint = false
      new MutationObserver(() => {
        if (document.querySelector('.cinema-site-header,.homepage-main,.customer-app,.movie-page,.account-profile-page,.auth-page')) window.__customerPaint = true
      }).observe(document, { childList: true, subtree: true })
    })
    for (const route of ['/', '/movies/123', '/showtimes', '/booking', '/payment/123', '/orders', '/account', '/notifications', '/news', '/info/about', '/missing', '/login', '/register', '/forgot-password', '/reset-password']) {
      await page.goto(base + route); await page.waitForURL(base + '/admin'); await page.locator('.cinema-admin').waitFor()
      assert.equal(await page.locator('.site-layout,.cinema-site-header,.cinema-site-footer').count(), 0)
      assert.equal(await page.evaluate(() => window.__customerPaint), false, route + ' must not flash customer UI')
    }
    assert.equal(await page.locator('.sidebar>footer button[aria-label="Đăng xuất"]').count(), 1)
    assert.equal(await page.locator('.app-footer button[aria-label="Đăng xuất"]').count(), 0)
    assert.equal(await page.locator('.sidebar>footer button[aria-label="Thông tin bản thử"]').count(), 0)
    await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click()
    await page.waitForURL(url => url.pathname === '/login'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).waitFor()
  } finally { await context.close() }
})

test('Admin modal login replaces homepage with 0–100 transition and waits for the Admin module', async () => {
  const { context, page } = await setup('ADMIN')
  try {
    await page.goto(base + '/')
    await page.getByRole('button', { name: /^Đăng nhập/ }).first().click()
    await page.getByLabel('Email', { exact: true }).fill('an@example.test')
    await page.getByLabel('Mật khẩu', { exact: true }).fill('Password12345')
    let release
    const loading = new Promise(resolve => { release = resolve })
    await page.route('**/src/features/admin/AdminPage.tsx', async route => { await loading; await route.continue() })
    await page.evaluate(() => {
      // Simulate a queued frame whose timestamp predates the transition effect.
      const frame = window.requestAnimationFrame.bind(window), seen = new WeakSet()
      window.requestAnimationFrame = callback => frame(time => {
        if (document.querySelector('.admin-entry') && !seen.has(callback)) { seen.add(callback); callback(0) }
        else callback(time)
      })
      window.__entrySamples = []; window.__entryStarted = false; window.__entryCustomerFlash = false
      new MutationObserver(() => {
        const progress = document.querySelector('.admin-entry [role="progressbar"]')
        if (progress) { window.__entryStarted = true; window.__entrySamples.push(Number(progress.getAttribute('aria-valuenow'))) }
        if (window.__entryStarted && document.querySelector('.homepage-main,.site-layout,.auth-dialog')) window.__entryCustomerFlash = true
      }).observe(document, { childList: true, subtree: true, attributes: true })
    })
    const start = Date.now()
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await page.getByRole('progressbar', { name: 'Tiến trình vào trang quản trị' }).waitFor()
    await delay(1150)
    assert.equal(await page.getByRole('progressbar').getAttribute('aria-valuenow'), '99')
    assert.equal(await page.locator('.cinema-admin,.site-layout').count(), 0)
    assert.equal(await page.locator('.admin-entry').evaluate(node => { const r=node.getBoundingClientRect(); return r.x===0 && r.y===0 && r.width===innerWidth && r.height===innerHeight }), true)
    if (process.env.CINEMA_ADMIN_ENTRY_QA_DIR) await page.screenshot({ path: process.env.CINEMA_ADMIN_ENTRY_QA_DIR + '/admin-entry-desktop.png', fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 })
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
    assert.equal(await page.locator('.admin-entry').evaluate(node => { const r=node.getBoundingClientRect(); return r.x===0 && r.y===0 && r.width===innerWidth && r.height===innerHeight }), true)
    if (process.env.CINEMA_ADMIN_ENTRY_QA_DIR) await page.screenshot({ path: process.env.CINEMA_ADMIN_ENTRY_QA_DIR + '/admin-entry-mobile.png', fullPage: true })
    release()
    await page.locator('.cinema-admin').waitFor()
    assert.ok(Date.now() - start >= 1000)
    const result = await page.evaluate(() => ({ samples: window.__entrySamples, flash: window.__entryCustomerFlash }))
    assert.equal(result.flash, false)
    assert.ok(result.samples.includes(0)); assert.ok(result.samples.some(n => n > 0 && n < 99)); assert.ok(result.samples.includes(100))
    assert.ok(result.samples.every((value, index) => index === 0 || value >= result.samples[index - 1]))
    assert.equal(new URL(page.url()).pathname, '/admin')
    await page.reload(); await page.locator('.cinema-admin').waitFor()
    assert.equal(await page.locator('.admin-entry').count(), 0)
  } finally { await context.close() }
})

test('logout during Admin entry cancels the timer and never reopens Admin', async () => {
  const { context, page } = await setup('ADMIN')
  try {
    await login(page)
    await page.getByRole('progressbar', { name: 'Tiến trình vào trang quản trị' }).waitFor()
    await page.evaluate(async path => (await import(path)).logoutSession(), path)
    await delay(1200)
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).waitFor()
    assert.equal(await page.locator('.admin-entry,.cinema-admin').count(), 0)
    assert.equal(new URL(page.url()).pathname, '/login')
  } finally { await context.close() }
})

test('live role refresh synchronizes role separation across tabs in both directions', async () => {
  const fixture = await setup(), { context, page } = fixture
  try {
    await login(page); await page.goto(base + '/')
    const other = await context.newPage(); await other.goto(base + '/')
    await other.getByRole('link', { name: 'Tài khoản của Nguyễn An', exact: true }).waitFor()
    fixture.setRole('ADMIN')
    await page.evaluate(async path => (await import(path)).refreshSession(true), path)
    for (const tab of [page, other]) { await tab.waitForURL(base + '/admin'); await tab.locator('.cinema-admin').waitFor() }
    fixture.setRole('CUSTOMER')
    await page.evaluate(async path => (await import(path)).refreshSession(true), path)
    for (const tab of [page, other]) { await tab.waitForURL(base + '/'); await tab.locator('.site-header--home').waitFor(); assert.equal(await tab.locator('.cinema-admin').count(), 0) }
  } finally { await context.close() }
})

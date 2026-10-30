import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
const base = 'http://127.0.0.1:4212'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4212', '--strictPort'], { stdio: 'ignore', env: { ...process.env, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/google-auth-4212' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function setup({ enabled = true, mode = 'ok', role = 'CUSTOMER', returnTo = '/orders' } = {}) {
  const context = await browser.newContext(), calls = { start: 0, complete: 0, sessions: 0, refresh: 0 }
  let active = false, failed = false
  const user = { accountId: '9007199254740993', fullName: 'Google User', email: 'test@example.test', role }
  await context.route('**/api/auth/**', async route => {
    const url = new URL(route.request().url()).pathname
    if (url.endsWith('/csrf')) return route.fulfill({ json: { headerName: 'X-XSRF-TOKEN', token: 'test-csrf-only' } })
    if (url.endsWith('/capability')) return route.fulfill({ json: { enabled } })
    if (url.endsWith('/start')) { calls.start++; assert.equal(route.request().method(), 'POST'); assert.equal(route.request().headers()['x-xsrf-token'], 'test-csrf-only'); return route.fulfill({ json: { authorizationPath: '/oauth2/authorization/google' } }) }
    if (url.endsWith('/complete')) {
      calls.complete++
      if (mode === 'existing') return route.fulfill({ status: 409, json: { code: 'existing_account' } })
      if (mode === 'outage' && !failed) { failed = true; return route.fulfill({ status: 503, json: {} }) }
      if (mode === 'name' && !route.request().postDataJSON()?.fullName) return route.fulfill({ status: 409, json: { code: 'profile_required' } })
      if (!active) { active = true; calls.sessions++ }
      return route.fulfill({ json: { returnTo } })
    }
    if (url.endsWith('/refresh')) { calls.refresh++; return route.fulfill({ status: active ? 200 : 401, json: active ? { accessToken: 'test-cinema-access', expiresAt: new Date(Date.now() + 900000).toISOString(), user } : {} }) }
    if (url.endsWith('/cancel') || url.endsWith('/logout')) { active = false; return route.fulfill({ status: 204 }) }
    if (url.endsWith('/finish')) return route.fulfill({ status: 204 })
    return route.fulfill({ status: 404, json: {} })
  })
  await context.route('**/oauth2/authorization/google', route => route.fulfill({ status: 302, headers: { location: base + '/login?google=' + (mode === 'cancel' ? 'cancelled' : 'complete') } }))
  const page = await context.newPage(); await page.goto(base + '/login')
  return { context, page, calls }
}
test('Google capability disabled never simulates login; enabled starts CSRF protected redirect and completes once', async () => {
  const disabled = await setup({ enabled: false })
  try { await disabled.page.getByRole('button', { name: 'Tiếp tục với Google' }).waitFor(); assert.equal(await disabled.page.getByRole('button', { name: 'Tiếp tục với Google' }).isDisabled(), true); assert.equal(disabled.calls.start, 0) } finally { await disabled.context.close() }
  const { context, page, calls } = await setup()
  try {
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click(); await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor()
    assert.equal(new URL(page.url()).pathname, '/orders'); assert.equal(calls.complete, 1); assert.equal(calls.sessions, 1)
    assert.equal(await page.evaluate(() => [...Object.values(localStorage), ...Object.values(sessionStorage)].some(value => value.includes('test-cinema-access'))), false)
    await page.goto(base + '/login?google=complete'); await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor(); assert.equal(calls.sessions, 1)
  } finally { await context.close() }
})
test('Google email is prefilled after logout when reopening login, without a password', async () => {
  const { context, page } = await setup()
  try {
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click()
    await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor()
    await page.evaluate(async () => (await import('/src/features/auth/realSession.ts')).logoutSession())
    await page.goto(base + '/login')
    await page.locator('#auth-email').waitFor()
    assert.equal(await page.locator('#auth-email').inputValue(), 'test@example.test')
    assert.equal(await page.locator('#auth-password').inputValue(), '')
    assert.equal(await page.evaluate(() => localStorage.getItem('cinema.auth.last-email.api.v1')), 'test@example.test')
  } finally { await context.close() }
})

test('cancel is explicit and does not create a session; completion network error can retry safely', async () => {
  const cancelled = await setup({ mode: 'cancel' })
  try { await cancelled.page.getByRole('button', { name: 'Tiếp tục với Google' }).click(); await cancelled.page.getByRole('alert').filter({ hasText: 'Bạn đã hủy' }).waitFor(); assert.equal(cancelled.calls.sessions, 0); assert.equal(cancelled.calls.complete, 0) } finally { await cancelled.context.close() }
  const { context, page, calls } = await setup({ mode: 'outage' })
  try { await page.getByRole('button', { name: 'Tiếp tục với Google' }).click(); await page.getByRole('button', { name: 'Thử lại Google', exact: true }).click(); await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor(); assert.equal(calls.sessions, 1); assert.equal(calls.complete, 2) } finally { await context.close() }
})
test('missing Google name asks for profile instead of inventing data; customer returnTo cannot enter admin', async () => {
  const { context, page, calls } = await setup({ mode: 'name', returnTo: '/admin' })
  try { await page.getByRole('button', { name: 'Tiếp tục với Google' }).click(); await page.getByLabel('Họ và tên', { exact: true }).fill('Tên thật'); await page.getByRole('button', { name: 'Hoàn tất đăng nhập' }).click(); await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor(); await page.waitForURL(url => url.pathname === '/'); assert.equal(new URL(page.url()).pathname, '/'); assert.equal(calls.sessions, 1) } finally { await context.close() }
})
test('completed Google session synchronizes another tab and logout there cancels local authority', async () => {
  const { context, page } = await setup()
  try {
    const other = await context.newPage(); await other.goto(base + '/login'); await other.getByRole('button', { name: 'Tiếp tục với Google' }).waitFor()
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click(); await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor()
    const loggedIn = await other.evaluate(async () => Boolean((await import('/src/features/auth/realSession.ts')).getAccessToken()))
    assert.equal(loggedIn, true)
    await other.evaluate(async () => (await import('/src/features/auth/realSession.ts')).logoutSession())
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).waitFor()
  } finally { await context.close() }
})

test('Google email conflict stays in the regular login form with a header and no callback screen', async () => {
  const { context, page, calls } = await setup({ mode: 'existing' })
  try {
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click()
    await page.getByRole('alert').filter({ hasText: 'phương thức đăng nhập hiện có' }).waitFor()
    assert.equal(new URL(page.url()).pathname, '/login')
    assert.equal(new URL(page.url()).searchParams.has('google'), false)
    assert.equal(await page.locator('.cinema-site-header').count(), 1)
    assert.equal(await page.locator('#auth-email').count(), 1)
    assert.equal(await page.getByRole('heading', { name: 'Đăng nhập Google', exact: true }).count(), 0)
    assert.equal(calls.sessions, 0)
  } finally { await context.close() }
})
test('successful Google return never paints a login or callback page before the destination', async () => {
  const { context, page } = await setup({ returnTo: '/' })
  try {
    await context.addInitScript(() => {
      if (new URLSearchParams(location.search).get('google') !== 'complete') return
      window.__googleFormFlash = false
      const observer = new MutationObserver(() => {
        if (document.querySelector('#auth-email') || document.querySelector('main .auth-form h1')) window.__googleFormFlash = true
      })
      observer.observe(document, { childList: true, subtree: true })
    })
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click()
    await page.getByRole('link', { name: 'Tài khoản của Google User' }).waitFor()
    assert.equal(new URL(page.url()).pathname, '/')
    assert.equal(await page.evaluate(() => window.__googleFormFlash), false)
    assert.equal(await page.getByRole('heading', { name: 'Đăng nhập Google', exact: true }).count(), 0)
  } finally { await context.close() }
})
test('login and registration full pages have one shared header; old callback route is removed', async () => {
  const { context, page } = await setup({ enabled: false })
  try {
    for (const path of ['/login', '/register']) {
      await page.goto(base + path)
      await page.locator('.cinema-site-header').waitFor()
      assert.equal(await page.locator('.cinema-site-header').count(), 1)
      assert.equal(await page.locator('.site-header--solid').count(), 1)
    }
    await page.goto(base + '/auth/google/callback')
    await page.getByRole('heading', { name: 'Không tìm thấy trang', exact: true }).waitFor()
  } finally { await context.close() }
})

test('Google Admin login always opens admin even with customer returnTo', async () => {
  const { context, page, calls } = await setup({ role: 'ADMIN', returnTo: '/booking?showtimeId=123' })
  try {
    await page.getByRole('button', { name: 'Tiếp tục với Google' }).click()
    await page.waitForURL(base + '/admin'); await page.locator('.cinema-admin').waitFor()
    assert.equal(await page.locator('.site-layout,.cinema-site-header,.cinema-site-footer').count(), 0)
    assert.equal(calls.sessions, 1); assert.equal(calls.complete, 1)
  } finally { await context.close() }
})

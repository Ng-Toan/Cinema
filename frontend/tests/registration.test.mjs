import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'

// Node's built-in runner + browser library. All email/API traffic is mocked.
let server, browser
const base = 'http://127.0.0.1:4178'
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4178', '--strictPort'], { cwd: process.cwd(), stdio: 'ignore', env: { ...process.env, VITE_API_BASE_URL: base } })
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(base)).ok) break } catch { /* wait for test server */ }
    if (server.exitCode !== null) throw new Error('Frontend test server exited')
    await delay(100)
  }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
const sent = () => ({ challengeId: 'f915727c-48b3-44a4-8c64-123456789012', serverTime: new Date().toISOString(), expiresAt: new Date(Date.now() + 300000).toISOString(), resendAt: new Date(Date.now() + 60000).toISOString() })
const proof = () => ({ verificationToken: 'x'.repeat(43), serverTime: new Date().toISOString(), expiresAt: new Date(Date.now() + 600000).toISOString() })
async function fixture(options = {}) {
  const page = await browser.newPage()
  if (options.clock) await page.clock.install()
  const calls = { send: 0, verify: 0, register: 0 }
  await page.route('**/api/auth/**', async route => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/verify')) { calls.verify++; return options.verify ? options.verify(route) : route.fulfill({ json: proof() }) }
    if (path.endsWith('/otp')) { calls.send++; assert.deepEqual(Object.keys(route.request().postDataJSON()), ['email']); return options.send ? options.send(route) : route.fulfill({ json: sent() }) }
    calls.register++; return options.register ? options.register(route) : route.fulfill({ status: 201, json: { fullName: 'Nguyễn An' } })
  })
  await page.goto(base + '/register')
  await page.getByLabel('Họ tên', { exact: true }).fill('Nguyễn An')
  await page.getByLabel('Ngày sinh', { exact: true }).fill('2000-02-29')
  await page.getByLabel('Email', { exact: true }).fill('an@example.test')
  await page.getByLabel('Mật khẩu', { exact: true }).fill('Mật khẩu mới 2026')
  await page.getByLabel('Xác nhận mật khẩu', { exact: true }).fill('Mật khẩu mới 2026')
  return { page, calls }
}
async function verifyEmail(page) {
  await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
  await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
  await page.getByRole('button', { name: 'Xác nhận', exact: true }).click()
  await page.getByText('✓ Email đã được xác minh', { exact: true }).waitFor()
}
test('happy path keeps proof only in memory, allows profile changes and prevents double registration', async () => {
  const { page, calls } = await fixture({ register: async route => { await delay(150); await route.fulfill({ status: 201, json: { fullName: 'Nguyễn An' } }) } })
  try {
    await verifyEmail(page)
    await page.getByLabel('Họ tên', { exact: true }).fill('Đào An')
    if (process.env.CINEMA_UI_SCREENSHOT) await page.screenshot({ path: process.env.CINEMA_UI_SCREENSHOT, fullPage: true })
    assert.equal(await page.getByText('✓ Email đã được xác minh', { exact: true }).count(), 1)
    assert.deepEqual(await page.evaluate(() => [Object.keys(localStorage), Object.keys(sessionStorage)]), [[], []])
    await page.getByRole('button', { name: 'Đăng ký', exact: true }).evaluate(button => { button.click(); button.click() })
    await page.getByRole('heading', { name: 'Đăng ký thành công' }).waitFor()
    assert.deepEqual(calls, { send: 1, verify: 1, register: 1 })
    await page.getByRole('link', { name: 'Về trang chủ' }).click()
    assert.equal(new URL(page.url()).pathname, '/')
  } finally { await page.close() }
})
test('changing email invalidates proof and editing other profile fields preserves form', async () => {
  const { page } = await fixture()
  try {
    await verifyEmail(page)
    await page.getByLabel('Email', { exact: true }).fill('other@example.test')
    assert.equal(await page.getByText('✓ Email đã được xác minh', { exact: true }).count(), 0)
    assert.equal(await page.getByRole('button', { name: 'Đăng ký', exact: true }).isDisabled(), true)
    assert.equal(await page.getByLabel('Họ tên', { exact: true }).inputValue(), 'Nguyễn An')
  } finally { await page.close() }
})
test('late send response cannot open a modal for changed email', async () => {
  let release
  const pending = new Promise(resolve => { release = resolve })
  const { page, calls } = await fixture({ send: async route => { await pending; await route.fulfill({ json: sent() }) } })
  try {
    await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
    await page.getByLabel('Email', { exact: true }).fill('new@example.test')
    release(); await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).waitFor()
    assert.equal(calls.send, 1)
    assert.equal(await page.locator('dialog').evaluate(d => d.open), false)
    assert.equal(await page.getByText('✓ Email đã được xác minh', { exact: true }).count(), 0)
  } finally { release(); await page.close() }
})
test('late verify response after email change is ignored', async () => {
  let release, entered
  const pending = new Promise(resolve => { release = resolve })
  const started = new Promise(resolve => { entered = resolve })
  const { page } = await fixture({ verify: async route => { entered(); await pending; await route.fulfill({ json: proof() }) } })
  try {
    await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
    await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
    await page.getByRole('button', { name: 'Xác nhận', exact: true }).click(); await started
    await page.getByRole('button', { name: 'Đóng', exact: true }).click()
    await page.getByLabel('Email', { exact: true }).fill('new@example.test')
    release(); await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).waitFor()
    assert.equal(await page.getByText('✓ Email đã được xác minh', { exact: true }).count(), 0)
  } finally { release(); await page.close() }
})
test('modal supports paste, focus, Escape and reopening without losing form', async () => {
  const { page } = await fixture()
  try {
    await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').evaluate(i => document.activeElement === i), true)
    await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
    await page.keyboard.press('Escape')
    assert.equal(await page.locator('dialog').evaluate(d => d.open), false)
    assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).inputValue(), 'Mật khẩu mới 2026')
    assert.equal(await page.getByRole('button', { name: 'Đăng ký', exact: true }).isDisabled(), true)
    await page.getByRole('button', { name: 'Nhập mã OTP', exact: true }).click()
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').inputValue(), '001234')
  } finally { await page.close() }
})
test('cooldown, resend and wrong/expired OTP remain in the same form', async () => {
  const { page, calls } = await fixture({ clock: true, verify: route => route.fulfill({ status: 400, json: { code: 'OTP_EXPIRED', message: 'Mã OTP đã hết hạn.' } }) })
  try {
    await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
    assert.equal(await page.getByRole('button', { name: /Gửi lại sau/ }).last().isDisabled(), true)
    await page.getByLabel('Mã OTP gồm 6 chữ số').fill('000000')
    await page.getByRole('button', { name: 'Xác nhận', exact: true }).click()
    await page.getByText('Mã OTP đã hết hạn.', { exact: true }).waitFor()
    await page.clock.fastForward(61000)
    await page.getByRole('button', { name: 'Gửi lại mã', exact: true }).click()
    await page.waitForFunction(() => document.querySelector('#otp')?.value === '')
    assert.equal(calls.send, 2)
    await page.getByRole('button', { name: 'Đóng', exact: true }).click()
    assert.equal(await page.getByLabel('Họ tên', { exact: true }).inputValue(), 'Nguyễn An')
  } finally { await page.close() }
})
test('network failures and rate limits show messages without clearing form', async () => {
  for (const mode of ['network', 'limit']) {
    const { page } = await fixture({ send: route => mode === 'network' ? route.abort('failed') : route.fulfill({ status: 429, headers: { 'Retry-After': '120' }, json: { code: 'RATE_LIMIT', message: 'Vui lòng chờ trước khi gửi lại mã.' } }) })
    try {
      await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
      await page.locator('form > fieldset > [role=alert]').filter({ hasText: mode === 'network' ? 'Không kết nối' : 'Vui lòng chờ' }).waitFor()
      assert.equal(await page.getByLabel('Họ tên', { exact: true }).inputValue(), 'Nguyễn An')
      assert.equal(await page.getByRole('button', { name: 'Đăng ký', exact: true }).isDisabled(), true)
    } finally { await page.close() }
  }
})
test('mobile modal fits the viewport and verification expires without discarding form', async () => {
  const { page } = await fixture({ clock: true })
  try {
    await page.setViewportSize({ width: 375, height: 812 })
    await verifyEmail(page)
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true)
    await page.clock.fastForward(601000)
    await page.waitForFunction(() => document.querySelector('button[type=submit]')?.disabled)
    assert.equal(await page.getByRole('button', { name: 'Đăng ký', exact: true }).isDisabled(), true)
    assert.equal(await page.getByLabel('Họ tên', { exact: true }).inputValue(), 'Nguyễn An')
    await page.getByRole('button', { name: 'Gửi mã OTP', exact: true }).click()
    await page.locator('dialog').waitFor({ state: 'visible' })
    const bounds = await page.locator('dialog').boundingBox()
    assert.ok(bounds.width <= 375)
    assert.ok(bounds.x >= 0)
  } finally { await page.close() }
})

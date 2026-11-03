import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'

let server, browser
const base = 'http://127.0.0.1:4178'
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4178', '--strictPort'], { cwd: process.cwd(), stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'demo', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/vite-registration-4178' } })
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(base)).ok) break } catch { /* wait for local fixture server */ }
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
    if (path.endsWith('/otp')) {
      calls.send++
      assert.deepEqual(Object.keys(route.request().postDataJSON()).sort(), ['fullName', 'email', 'phone', 'dateOfBirth', 'password', 'confirmPassword'].sort())
      return options.send ? options.send(route) : route.fulfill({ json: sent() })
    }
    calls.register++
    assert.equal(route.request().postDataJSON().verificationToken, 'x'.repeat(43))
    return options.register ? options.register(route) : route.fulfill({ status: 201, json: { fullName: 'Nguyễn An' } })
  })
  await page.goto(base + '/register')
  if (!options.empty) {
    await page.getByLabel('Họ và tên', { exact: true }).fill('Nguyễn An')
    await page.getByLabel('Ngày sinh', { exact: true }).fill('2000-02-29')
    await page.getByLabel('Số điện thoại', { exact: true }).fill('0912345678')
    await page.getByLabel('Email', { exact: true }).fill('an@example.test')
    await page.getByLabel('Mật khẩu', { exact: true }).fill('Mật khẩu mới 2026')
    await page.getByLabel('Xác nhận mật khẩu', { exact: true }).fill('Mật khẩu mới 2026')
  }
  return { page, calls }
}
async function next(page) {
  await page.getByRole('button', { name: 'Tiếp tục', exact: true }).click()
  await page.getByRole('heading', { name: 'Xác thực email', exact: true }).waitFor()
}
async function confirm(page) {
  await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
  await page.getByRole('button', { name: 'Xác nhận và đăng ký', exact: true }).click()
}
async function paste(page, input, value) {
  await page.context().grantPermissions(['clipboard-read', 'clipboard-write'])
  await page.evaluate(text => navigator.clipboard.writeText(text), value)
  await input.focus()
  await input.press('Control+V')
}
test('two-step happy path verifies then registers once and stores no browser credentials', async () => {
  const { page, calls } = await fixture({ register: async route => { await delay(120); await route.fulfill({ status: 201, json: {} }) } })
  try {
    if (process.env.CINEMA_UI_SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.CINEMA_UI_SCREENSHOT_DIR}/details.png`, fullPage: true })
    await next(page)
    if (process.env.CINEMA_UI_SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.CINEMA_UI_SCREENSHOT_DIR}/otp.png`, fullPage: true })
    assert.equal(await page.locator('dialog').count(), 0)
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').evaluate(i => document.activeElement === i), true)
    assert.equal(calls.register, 0)
    await paste(page, page.getByLabel('Mã OTP gồm 6 chữ số'), '001234')
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').inputValue(), '001234')
    assert.equal(calls.verify, 0)
    assert.equal(await page.locator('.otp-slots span').count(), 6)
    assert.deepEqual(await page.evaluate(() => [Object.keys(localStorage), Object.keys(sessionStorage)]), [[], []])
    await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).evaluate(button => { button.click(); button.click() })
    await page.getByRole('heading', { name: 'Đăng ký thành công' }).waitFor()
    assert.deepEqual(calls, { send: 1, verify: 1, register: 1 })
    await page.getByRole('link', { name: 'Về trang chủ' }).click()
    assert.equal(new URL(page.url()).pathname, '/')
  } finally { await page.close() }
})
test('invalid details do not send OTP and every empty field gets an error', async () => {
  const { page, calls } = await fixture({ empty: true })
  try {
    await page.getByRole('button', { name: 'Tiếp tục' }).click()
    await page.waitForFunction(() => document.querySelectorAll('[aria-invalid=true]').length === 6)
    assert.equal(calls.send, 0)
  } finally { await page.close() }
})
test('phone rejects overlong typing/paste without truncation and supports selection replacement', async () => {
  const { page, calls } = await fixture()
  try {
    const phone = page.getByLabel('Số điện thoại', { exact: true })
    assert.equal(await phone.getAttribute('type'), 'tel')
    assert.equal(await phone.getAttribute('inputmode'), 'numeric')
    assert.equal(await phone.getAttribute('maxlength'), '10')
    await phone.focus(); await phone.press('End'); await phone.press('1')
    await page.getByText('Số điện thoại không được quá 10 chữ số.', { exact: false }).waitFor()
    assert.equal(await phone.inputValue(), '0912345678')
    await phone.press('Control+A')
    await paste(page, phone, '09876543210')
    assert.equal(await phone.inputValue(), '0912345678')
    await page.getByRole('button', { name: 'Tiếp tục' }).click()
    assert.equal(calls.send, 0)
    await phone.evaluate(input => input.setSelectionRange(2, 5))
    await paste(page, phone, '999')
    assert.equal(await phone.inputValue(), '0999945678')
  } finally { await page.close() }
})
test('back preserves all data and reuses the same challenge for unchanged email', async () => {
  const { page, calls } = await fixture()
  try {
    await next(page)
    await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
    await page.getByRole('button', { name: 'Quay lại sửa thông tin' }).click()
    assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).inputValue(), 'Mật khẩu mới 2026')
    await page.getByLabel('Họ và tên').fill('Đào An')
    await next(page)
    assert.equal(calls.send, 1)
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').inputValue(), '001234')
    await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).click()
    await page.getByRole('heading', { name: 'Đăng ký thành công' }).waitFor()
  } finally { await page.close() }
})
test('changing email after verified proof discards it and requires a new challenge', async () => {
  const { page, calls } = await fixture({ register: route => route.fulfill({ status: 503, json: { message: 'Tạm thời chưa tạo được tài khoản.' } }) })
  try {
    await next(page); await confirm(page)
    await page.getByText('Tạm thời chưa tạo được tài khoản.', { exact: true }).waitFor()
    await page.getByRole('button', { name: 'Quay lại sửa thông tin' }).click()
    await page.getByLabel('Email', { exact: true }).fill('new@example.test')
    await next(page)
    assert.equal(calls.send, 2)
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').inputValue(), '')
    assert.equal(calls.verify, 1)
  } finally { await page.close() }
})
test('retryable registration error reuses proof without verifying consumed OTP again', async () => {
  let attempts = 0
  const { page, calls } = await fixture({ register: route => ++attempts === 1 ? route.fulfill({ status: 503, json: { message: 'Tạm thời chưa tạo được tài khoản.' } }) : route.fulfill({ status: 201, json: {} }) })
  try {
    await next(page); await confirm(page)
    await page.getByText('Tạm thời chưa tạo được tài khoản.', { exact: true }).waitFor()
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').count(), 0)
    await page.getByRole('button', { name: 'Quay lại sửa thông tin' }).click()
    await next(page)
    assert.equal(calls.send, 1)
    await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).click()
    await page.getByRole('heading', { name: 'Đăng ký thành công' }).waitFor()
    assert.deepEqual(calls, { send: 1, verify: 1, register: 2 })
  } finally { await page.close() }
})
test('failed or ambiguous send preserves form, never retries automatically and allows immediate manual retry', async () => {
  for (const network of [false, true]) {
    const { page, calls } = await fixture({ send: route => network ? route.abort('failed') : route.fulfill({ status: 503, json: { message: 'Chưa gửi được email.' } }) })
    try {
      await page.getByRole('button', { name: 'Tiếp tục' }).click()
      await page.getByRole('alert').filter({ hasText: network ? 'Không kết nối' : 'Chưa gửi' }).waitFor()
      assert.equal(await page.getByLabel('Số điện thoại', { exact: true }).inputValue(), '0912345678')
      assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).inputValue(), 'Mật khẩu mới 2026')
      assert.equal(calls.send, 1)
      assert.equal(await page.getByRole('heading', { name: 'Tạo tài khoản' }).count(), 1)
      await page.getByRole('button', { name: 'Tiếp tục' }).click()
      await page.getByRole('alert').filter({ hasText: network ? 'Không kết nối' : 'Chưa gửi' }).waitFor()
      assert.equal(calls.send, 2)
    } finally { await page.close() }
  }
})
test('wrong OTP, cooldown, explicit resend and expiry stay in step two', async () => {
  const { page, calls } = await fixture({ clock: true, verify: route => route.fulfill({ status: 400, json: { code: 'OTP_INVALID', message: 'Mã OTP chưa đúng.' } }) })
  try {
    await next(page)
    assert.equal(await page.getByRole('button', { name: 'Gửi lại mã', exact: true }).isDisabled(), true)
    await confirm(page)
    await page.getByText('Mã OTP chưa đúng.', { exact: true }).waitFor()
    assert.equal(calls.register, 0)
    await page.clock.fastForward(61000)
    await page.getByRole('button', { name: 'Gửi lại mã', exact: true }).click()
    await page.waitForFunction(() => document.querySelector('#otp')?.value === '')
    assert.equal(calls.send, 2)
    await page.clock.fastForward(301000)
    await page.getByText('Mã OTP đã hết hạn hoặc không còn khả dụng.', { exact: false }).waitFor()
    assert.equal(await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).isDisabled(), true)
  } finally { await page.close() }
})
test('mobile layout, password toggles and keyboard editing do not overflow', async () => {
  const { page } = await fixture()
  try {
    await page.setViewportSize({ width: 375, height: 812 })
    await page.getByRole('button', { name: 'Hiện mật khẩu', exact: true }).click()
    assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).getAttribute('type'), 'text')
    assert.equal(await page.getByLabel('Xác nhận mật khẩu', { exact: true }).getAttribute('type'), 'password')
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
    await next(page)
    const otp = page.getByLabel('Mã OTP gồm 6 chữ số')
    await otp.fill('001234'); await otp.press('End'); await otp.press('Backspace'); await otp.press('5')
    assert.equal(await otp.inputValue(), '001235')
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
  } finally { await page.close() }
})

test('rate limit message preserves form and blocks immediate repeat send', async () => {
  const { page, calls } = await fixture({ send: route => route.fulfill({ status: 429, headers: { 'Retry-After': '120' }, json: { code: 'RATE_LIMIT', message: 'Vui lòng chờ trước khi gửi lại mã.' } }) })
  try {
    await page.getByRole('button', { name: 'Tiếp tục' }).click()
    await page.getByRole('alert').filter({ hasText: 'Vui lòng chờ trước' }).waitFor()
    await page.getByRole('button', { name: 'Tiếp tục' }).click()
    await page.getByRole('alert').filter({ hasText: 'giây trước khi gửi lại' }).waitFor()
    assert.equal(calls.send, 1)
    assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).inputValue(), 'Mật khẩu mới 2026')
  } finally { await page.close() }
})
test('expired proof cannot be retried as a valid credential and profile stays available', async () => {
  const { page, calls } = await fixture({ clock: true, register: route => route.fulfill({ status: 503, json: { message: 'Tạm thời chưa tạo được tài khoản.' } }) })
  try {
    await next(page); await confirm(page)
    await page.getByText('Tạm thời chưa tạo được tài khoản.', { exact: true }).waitFor()
    await page.clock.fastForward(601000)
    await page.getByLabel('Mã OTP gồm 6 chữ số').waitFor()
    assert.equal(await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).isDisabled(), true)
    await page.getByRole('button', { name: 'Quay lại sửa thông tin' }).click()
    assert.equal(await page.getByLabel('Mật khẩu', { exact: true }).inputValue(), 'Mật khẩu mới 2026')
    await next(page)
    assert.equal(calls.send, 2)
    assert.equal(calls.register, 1)
  } finally { await page.close() }
})
test('pending request disables edits and navigation until its response arrives', async () => {
  let release, entered
  const pending = new Promise(resolve => { release = resolve })
  const started = new Promise(resolve => { entered = resolve })
  const { page, calls } = await fixture({ verify: async route => { entered(); await pending; await route.fulfill({ json: proof() }) } })
  try {
    await next(page)
    await page.getByLabel('Mã OTP gồm 6 chữ số').fill('001234')
    await page.getByRole('button', { name: 'Xác nhận và đăng ký' }).click(); await started
    assert.equal(await page.getByRole('button', { name: 'Quay lại sửa thông tin' }).isDisabled(), true)
    assert.equal(await page.getByLabel('Mã OTP gồm 6 chữ số').isDisabled(), true)
    assert.equal(calls.register, 0)
    release()
    await page.getByRole('heading', { name: 'Đăng ký thành công' }).waitFor()
  } finally { release(); await page.close() }
})

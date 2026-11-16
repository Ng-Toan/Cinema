import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'

const base = 'http://127.0.0.1:4263'
let server, browser

before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4263', '--strictPort'], {
    stdio: 'ignore',
    env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api',
      VITE_API_BASE_URL: base, VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED: 'true',
      CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/refunds-4263' },
  })
  for (let i = 0; i < 150; i++) {
    try { if ((await fetch(base)).ok) break } catch { /* starting */ }
    await delay(100)
  }
  browser = await chromium.launch({ headless: true })
})

after(async () => { await browser?.close(); server?.kill() })

async function open(role, handle) {
  const context = await browser.newContext({ reducedMotion: 'reduce' })
  await context.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname
    if (!path.startsWith('/api/')) return route.continue()
    if (path === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture', headerName: 'X-XSRF-TOKEN' } })
    if (path === '/api/auth/refresh') return route.fulfill({ json: {
      accessToken: 'fixture', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture',
      user: { role, accountId: '20', fullName: 'Cinema Test', email: 'test@example.test' },
    } })
    return handle(route, path)
  })
  const page = await context.newPage()
  page.setDefaultTimeout(12000)
  return { page, context }
}

test('customer sees full refund amount, then a lost cancel response removes the QR after reloading', async () => {
  let cancelled = false
  const { page, context } = await open('CUSTOMER', (route, path) => {
    if (path === '/api/orders/42/cancel') {
      assert.equal(route.request().method(), 'POST')
      assert.equal(route.request().headers()['x-xsrf-token'], 'fixture')
      cancelled = true
      return route.abort()
    }
    if (path === '/api/orders/42') return route.fulfill({ json: {
      id: '42', title: 'Cinema test', startAt: '2026-11-06T12:00:00Z', state: cancelled ? 'CANCELLED' : 'CONFIRMED',
      canCancel: !cancelled, canPay: false, ticketTotal: 80000, foodTotal: 35000, total: 115000,
      refundState: cancelled ? 'UNKNOWN' : null, cancellation: cancelled ? { id: '7', amount: 115000, status: 'UNKNOWN' } : null,
      tickets: [{ code: 'cinema-qr', seat: 'A1', status: cancelled ? 'VOID' : 'VALID' }],
      presentation: { info: { id: '42', title: 'Cinema test', room: 'Phòng 01', startAt: '2026-11-06T12:00:00Z', bookingStatus: cancelled ? 'CANCELLED' : 'CONFIRMED', paymentStatus: 'SUCCEEDED' },
        seats: [{ code: 'A1', type: 'Thường', price: 80000 }], foods: [{ name: 'Bắp', quantity: 1, price: 35000 }], ticketCount: 1, places: 1, showStarted: false,
        electronicTicket: cancelled ? null : { code: 'CN-FIXTURE', payload: 'CINEMA\nMa ve: CN-FIXTURE\nGhe: A1' } },
    } })
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/orders/42')
    await page.locator('canvas[aria-label="Mã QR chung của đơn"]').waitFor()
    const openCancel = () => page.getByRole('button', { name: 'Hủy đơn', exact: true }).click()
    await openCancel()
    const popup = page.locator('.swal2-popup')
    await popup.getByText(/115[.,]000/).waitFor()
    await popup.getByRole('button', { name: 'Hủy', exact: true }).click()
    assert.equal(cancelled, false)
    await openCancel()
    await popup.getByRole('button', { name: 'Xác nhận hủy đơn', exact: true }).click()
    await page.getByText('Vé đã hủy', { exact: true }).waitFor()
    assert.equal(await page.locator('canvas').count(), 0)
    await page.getByText(/Hoàn tiền · Chờ xác nhận/).waitFor()
  } finally { await context.close() }
})

test('admin records a manual refund even when the frontend provider controls are enabled', async () => {
  let status = 'UNKNOWN'
  let confirmations = 0
  const row = () => ({
    id: '7', booking: '42', payment: '8', reason: 'CUSTOMER_CANCEL', status, customer: 'Nguyễn Văn An',
    createdAt: '2026-11-05T09:00:00Z', amount: 115000, bookingStatus: 'CANCELLED', paymentStatus: 'SUCCEEDED',
  })
  const detail = () => ({ refund: row(), manualConfirmationEnabled: true, automaticProcessingEnabled: false,
    attempts: [{ number: 1, result: 'UNKNOWN', response: 'UNVERIFIED_RESPONSE' }], tickets: [] })
  const { page, context } = await open('ADMIN', (route, path) => {
    if (path === '/api/admin/refunds') return route.fulfill({ json: [row()] })
    if (path === '/api/admin/refunds/7') return route.fulfill({ json: detail() })
    if (path === '/api/admin/refunds/7/confirm') {
      assert.equal(route.request().method(), 'POST')
      assert.equal(route.request().headers()['x-xsrf-token'], 'fixture')
      confirmations++
      status = 'SUCCEEDED'
      return route.fulfill({ json: detail() })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/admin/refunds?id=7')
    const confirm = page.getByRole('button', { name: 'Xác nhận hoàn tiền', exact: true })
    await confirm.waitFor()
    assert.equal(await page.getByRole('button', { name: 'Đối soát', exact: true }).count(), 0)
    assert.equal(await page.getByText('Lịch sử xử lý', { exact: true }).count(), 0)
    await confirm.click()
    const popup = page.locator('.swal2-popup')
    await popup.getByText(/115[.,]000.*DON-042/).waitFor()
    await popup.getByRole('button', { name: 'Hủy', exact: true }).click()
    assert.equal(confirmations, 0)
    await confirm.click()
    await popup.getByRole('button', { name: 'Xác nhận đã hoàn' }).click()
    await page.getByText('Đã ghi nhận hoàn tiền thành công.').waitFor()
    assert.equal(await confirm.count(), 0)
    assert.equal(confirmations, 1)
  } finally { await context.close() }
})

test('admin can reconcile UNKNOWN, then retry a verified failed refund', async () => {
  const actions = []
  let status = 'UNKNOWN'
  const row = () => ({ id: '7', booking: '42', payment: '8', reference: 'refund-reference', reason: 'CUSTOMER_CANCEL',
    status, customer: 'Nguyễn Văn An', createdAt: '2026-11-05T09:00:00Z', amount: 115000, bookingStatus: 'CANCELLED', paymentStatus: 'SUCCEEDED', canRetry: status === 'FAILED' })
  const detail = () => ({ refund: row(), automaticProcessingEnabled: false, attempts: [], tickets: [{ code: 'void-ticket', seat: 'A1', status: 'VOID' }] })
  const { page, context } = await open('ADMIN', (route, path) => {
    if (path === '/api/admin/refunds') {
      const booking = new URL(route.request().url()).searchParams.get('booking')
      return route.fulfill({ json: booking && booking !== '42' ? [] : [row()] })
    }
    if (path === '/api/admin/refunds/7') return route.fulfill({ json: detail() })
    if (path === '/api/admin/refunds/7/reconcile' || path === '/api/admin/refunds/7/retry') {
      const action = path.split('/').at(-1)
      actions.push(action)
      status = action === 'reconcile' ? 'FAILED' : 'SUCCEEDED'
      return route.fulfill({ json: detail() })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/admin/refunds')
    await page.getByRole('columnheader', { name: 'Khách hàng' }).waitFor()
    const evidence = process.env.CINEMA_REFUND_UI_EVIDENCE
    if (evidence) await page.screenshot({ path: evidence + '/refund-table.png' })
    await page.getByRole('cell', { name: 'Nguyễn Văn An' }).waitFor()
    await page.getByRole('button', { name: 'Bộ lọc', exact: true }).click()
    await page.getByLabel('Mã đơn', { exact: true }).fill('DON-999')
    await Promise.all([
      page.waitForResponse(response => response.url().endsWith('/api/admin/refunds?booking=999') && response.ok()),
      page.getByRole('button', { name: 'Tra cứu', exact: true }).click(),
    ])
    await page.getByRole('heading', { name: 'Không có dữ liệu phù hợp' }).waitFor()
    await page.getByRole('button', { name: 'Xóa mã đơn', exact: true }).click()
    await page.getByRole('cell', { name: 'Nguyễn Văn An' }).waitFor()
    await page.setViewportSize({ width: 390, height: 844 })
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1))
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.getByRole('button', { name: 'Xem chi tiết 7', exact: true }).click()
    await page.getByRole('dialog').getByText('void-ticket', { exact: true }).waitFor()
    await page.getByRole('dialog').getByText(/Đang tạm dừng xử lý tự động/).waitFor()
    if (evidence) await page.screenshot({ path: evidence + '/refund-details.png' })
    assert.equal(await page.getByRole('button', { name: 'Thử hoàn lại' }).count(), 0)
    await page.getByRole('button', { name: 'Đối soát', exact: true }).click()
    await Promise.all([
      page.waitForResponse(response => response.url().endsWith('/api/admin/refunds/7/retry') && response.ok()),
      page.getByRole('button', { name: 'Thử hoàn lại', exact: true }).click(),
    ])
    await page.getByRole('dialog').locator('.badge.green').getByText('Thành công', { exact: true }).waitFor()
    assert.deepEqual(actions, ['reconcile', 'retry'])
  } finally { await context.close() }
})

test('Admin follows live booking, ticket, payment, refund and account links', async () => {
  const timestamp = '2026-11-05T09:00:00Z'
  const booking = { id: '42', bookingId: '42', bookingCode: 'booking-42', accountId: '21', customer: 'Khách liên kết',
    accountStatus: 'ACTIVE', movie: 'Cinema test', room: 'Phòng 01', startAt: timestamp, createdAt: timestamp,
    code: 'booking-42', status: 'CANCELLED', amount: 115000 }
  const ticket = { ...booking, id: '43', code: 'ticket-43', status: 'VOID', seat: 'A1', voidedAt: timestamp }
  const payment = { ...booking, id: '44', code: 'payment-44', status: 'SUCCEEDED', provider: 'VNPAY' }
  const refund = { id: '45', booking: '42', payment: '44', accountId: '21', customer: booking.customer,
    reference: 'refund-45', status: 'UNKNOWN', bookingStatus: 'CANCELLED', paymentStatus: 'SUCCEEDED',
    createdAt: timestamp, amount: 115000, reason: 'CUSTOMER_CANCEL' }
  const entries = { bookings: booking, tickets: ticket, payments: payment }
  const seen = []
  const { page, context } = await open('ADMIN', (route, path) => {
    const [, entity, id] = path.match(/^\/api\/admin\/transactions\/(bookings|tickets|payments)(?:\/(\d+))?$/) ?? []
    if (entity && id === entries[entity].id) return route.fulfill({ json: {
      selected: entries[entity], booking, lines: [{ name: 'Bắp', type: 'Bắp & nước', quantity: 1, amount: 35000 }],
      tickets: [ticket], payments: [payment], refunds: [refund],
    } })
    if (entity && !id) {
      seen.push([entity, new URL(route.request().url()).searchParams.get('account')])
      return route.fulfill({ json: { rows: [entries[entity]], next: null } })
    }
    if (path === '/api/admin/refunds') return route.fulfill({ json: [refund] })
    if (path === '/api/admin/refunds/45') return route.fulfill({ json: { refund, attempts: [], tickets: [] } })
    if (path === '/api/admin/accounts') return route.fulfill({ json: { items: [], total: 0 } })
    if (path === '/api/admin/accounts/21') return route.fulfill({ json: {
      accountId: '21', fullName: booking.customer, status: 'ACTIVE', role: 'CUSTOMER', createdAt: timestamp,
    } })
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/admin/bookings')
    await page.getByRole('cell', { name: 'DON-042', exact: true }).waitFor()
    await page.getByRole('button', { name: 'Xem chi tiết 42' }).click()
    await page.getByRole('dialog').getByText('Bắp', { exact: true }).waitFor()
    await page.getByRole('tab', { name: 'Vé', exact: true }).click()
    await page.getByRole('link', { name: /Xem chi tiết (VE-043|TT-044|HT-045)/ }).click()
    await page.getByRole('dialog').getByText('Vô hiệu', { exact: true }).waitFor()
    await page.getByRole('tab', { name: 'Thanh toán', exact: true }).click()
    await page.getByRole('link', { name: /Xem chi tiết (VE-043|TT-044|HT-045)/ }).click()
    await page.getByRole('dialog').getByText('VNPAY', { exact: true }).waitFor()
    await page.getByRole('tab', { name: 'Hoàn tiền', exact: true }).click()
    await page.getByRole('link', { name: /Xem chi tiết (VE-043|TT-044|HT-045)/ }).click()
    await page.getByRole('dialog').getByRole('link', { name: 'DON-042 · Đã hủy' }).click()
    await page.getByRole('dialog').getByRole('link', { name: booking.customer }).click()
    await page.getByRole('navigation', { name: 'Giao dịch của tài khoản' }).getByRole('link', { name: 'Đơn đặt vé' }).click()
    await page.getByRole('cell', { name: booking.customer }).waitFor()
    assert.ok(seen.some(([entity, account]) => entity === 'bookings' && account === '21'))
  } finally { await context.close() }
})

test('refund shows the next manual check time and explains an unverified provider response', async () => {
  const actions = []
  const refund = { id: '7', booking: '42', payment: '8', reference: 'refund-reference', reason: 'CUSTOMER_CANCEL',
    status: 'UNKNOWN', customer: 'Khách đối soát', amount: 410000, canRetry: false, bookingStatus: 'CANCELLED',
    paymentStatus: 'SUCCEEDED', createdAt: new Date(Date.now() - 4 * 3600000).toISOString(),
    reconcileAvailableAt: null, nextCheckAt: new Date(Date.now() + 300000).toISOString() }
  let diagnostic = null
  const detail = () => ({ refund, serverNow: new Date().toISOString(), tickets: [], attempts: [
    { number: 1, result: 'UNKNOWN', requestedAt: refund.createdAt, response: diagnostic },
  ] })
  const { page, context } = await open('ADMIN', (route, path) => {
    if (path === '/api/admin/refunds') return route.fulfill({ json: [refund] })
    if (path === '/api/admin/refunds/7') {
      refund.reconcileAvailableAt ??= new Date(Date.now() + 2200).toISOString()
      return route.fulfill({ json: detail() })
    }
    if (path === '/api/admin/refunds/7/reconcile') {
      actions.push('reconcile')
      if (actions.length === 1) return route.fulfill({ status: 409, json: {
        code: 'refund_state', message: 'Khoản hoàn vừa được kiểm tra. Vui lòng tải lại thời điểm đối soát.',
      } })
      diagnostic = 'UNVERIFIED_PROVIDER_CODE_99'
      return route.fulfill({ json: detail() })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/admin/refunds?id=7')
    await page.getByRole('dialog').getByText(/Lịch tự động tiếp theo/).waitFor()
    const button = page.getByRole('button', { name: 'Đối soát', exact: true })
    assert.equal(await button.isDisabled(), true)
    await button.click()
    await page.getByRole('alert').filter({ hasText: /Khoản hoàn vừa được kiểm tra/ }).waitFor()
    await button.click()
    await page.getByText('VNPAY trả mã lỗi 99, phản hồi chưa có chữ ký hợp lệ. Khoản hoàn chưa được xác nhận.', { exact: true }).waitFor()
    await page.getByText(/Đã truy vấn VNPAY/).waitFor()
    assert.equal(await page.getByRole('button', { name: 'Thử hoàn lại' }).count(), 0)
    assert.deepEqual(actions, ['reconcile', 'reconcile'])
  } finally { await context.close() }
})

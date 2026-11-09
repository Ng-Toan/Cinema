import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir, writeFile, readFile } from 'node:fs/promises'
import path from 'node:path'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'

const base = 'http://127.0.0.1:4264'
const apiBase = 'http://127.0.0.1:4265'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4264', '--strictPort'], {
    stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: apiBase, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/my-orders-4264' },
  })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })

const info = { id: '42', title: 'Hành Tinh Thứ Chín – Chuyến phiêu lưu', posterUrl: '/api/movie-assets/fixture.jpg', room: 'Phòng 01', startAt: '2026-11-12T11:00:00Z', bookingStatus: 'CONFIRMED', paymentStatus: 'SUCCEEDED', refundStatus: null, total: 310000, legacyMetadata: false }
const seats = ['F2', 'F10'].map(code => ({ code, type: 'VIP', price: 100000, ticketStatus: 'VALID' }))
const foods = [{ name: 'Combo đôi', quantity: 1, price: 110000 }]
const code = 'CN-8K4M7PFIXTURE'
const payload = 'CINEMA\nMa ve: ' + code + '\nPhim: ' + info.title + '\nNgay: 12/11/2026\nGio: 18:00\nPhong: Phòng 01\nGhe: F2, F10\nBap nuoc: Combo đôi x1'
const card = { info, seats, ticketCount: 2, places: 2, showStarted: false }
const order = { id: '42', title: info.title, startAt: info.startAt, state: 'CONFIRMED', canCancel: true, canPay: false, paymentEnabled: true, automaticProcessingEnabled: false, ticketTotal: 200000, foodTotal: 110000, total: 310000, refundState: null, cancellation: null, tickets: [], presentation: { ...card, foods, electronicTicket: { code, payload } } }

async function open(viewport, handle) {
  const context = await browser.newContext({ viewport, reducedMotion: 'reduce' })
  await context.route('**/api/**', async route => {
    const url = new URL(route.request().url()), p = url.pathname
    if (!p.startsWith('/api/')) return route.continue()
    const fulfill = options => route.fulfill({ ...options, headers: { 'Access-Control-Allow-Origin': base, 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'Authorization, Content-Type, X-XSRF-TOKEN', 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', ...options.headers } })
    if (route.request().method() === 'OPTIONS') return fulfill({ status: 204, body: '' })
    if (p === '/api/movie-assets/fixture.jpg') return fulfill({ contentType: 'image/jpeg', body: await readFile(new URL('../public/homepage/assets/poster-1.jpg', import.meta.url)) })
    if (p === '/api/auth/csrf') return fulfill({ json: { token: 'fixture', headerName: 'X-XSRF-TOKEN' } })
    if (p === '/api/auth/refresh') return fulfill({ json: { accessToken: 'fixture', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture', user: { role: 'CUSTOMER', accountId: '20', fullName: 'Cinema Test', email: 'test@example.test' } } })
    return handle({ fulfill }, url)
  })
  const page = await context.newPage(); page.setDefaultTimeout(10000)
  return { page, context }
}
async function capture(page, name) {
  if (!process.env.CINEMA_QA_DIR) return
  await mkdir(process.env.CINEMA_QA_DIR, { recursive: true })
  await page.screenshot({ path: path.join(process.env.CINEMA_QA_DIR, name + '.png'), fullPage: true })
}

test('valid QR remains during the show and disappears only after backend confirms the show ended', async () => {
  let ended = false
  const { page, context } = await open({ width: 390, height: 844 }, (route, url) => {
    if (url.pathname === '/api/orders/42') return route.fulfill({ json: { ...order, canCancel: false, presentation: { ...order.presentation, showStarted: true, showEnded: ended, electronicTicket: ended ? null : order.presentation.electronicTicket } } })
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/orders/42')
    await page.getByLabel('Mã QR chung của đơn').waitFor()
    ended = true
    await page.reload()
    await page.getByText('Suất đã kết thúc · Không còn QR xuất trình', { exact: true }).waitFor()
    assert.equal(await page.getByLabel('Mã QR chung của đơn').count(), 0)
  } finally { await context.close() }
})

test('API tabs and pagination survive detail/back, with independent booking/refund labels', async () => {
  const requests = []
  const { page, context } = await open({ width: 1440, height: 1000 }, (route, url) => {
    if (url.pathname === '/api/orders/42') return route.fulfill({ json: order })
    if (url.pathname === '/api/orders') {
      requests.push(url.search)
      const tab = url.searchParams.get('tab'), index = Number(url.searchParams.get('page'))
      const cancelled = { ...card, info: { ...info, id: '41', title: 'Cuộc Phiêu Lưu Dưới Đại Dương', bookingStatus: 'CANCELLED', refundStatus: 'UNKNOWN' } }
      return route.fulfill({ json: { items: tab === 'UPCOMING' ? [card] : [card, cancelled], total: 17, page: index, size: 8, tab } })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  try {
    await page.goto(base + '/orders', { waitUntil: 'domcontentloaded' })
    await page.getByText('Hoàn tiền · Đang đối soát', { exact: true }).waitFor()
    await page.waitForFunction(() => document.querySelector('.orders-poster img')?.naturalWidth > 0)
    assert.ok((await page.locator('.orders-poster img').first().getAttribute('src')).startsWith(apiBase))
    await capture(page, 'orders-desktop')
    await page.getByRole('button', { name: 'Sắp xem', exact: true }).click()
    await page.getByRole('button', { name: 'Trang sau' }).click()
    await page.waitForURL(/page=1/)
    await page.getByRole('link', { name: 'Xem chi tiết' }).click()
    await page.getByLabel('Mã QR chung của đơn').waitFor()
    await page.waitForFunction(() => document.querySelector('.orders-detail-poster img')?.naturalWidth > 0)
    assert.ok((await page.locator('.orders-detail-poster img').getAttribute('src')).startsWith(apiBase))
    assert.equal(await page.locator('canvas').count(), 1)
    const qrBox = await page.getByLabel('Mã QR chung của đơn').boundingBox()
    assert.ok(Math.abs(qrBox.width - qrBox.height) < 1, 'QR must remain square on mobile')
    await capture(page, 'detail-desktop')
    await page.setViewportSize({ width: 390, height: 844 })
    await capture(page, 'detail-mobile')
    const canvas = page.getByLabel('Mã QR chung của đơn')
    await page.waitForFunction(() => document.querySelector('.orders-qr canvas')?.width > 300)
    if (process.env.CINEMA_QA_DIR) {
      const bytes = await canvas.evaluate(el => el.toDataURL('image/png').split(',')[1])
      await writeFile(path.join(process.env.CINEMA_QA_DIR, 'qr-normal.png'), Buffer.from(bytes, 'base64'))
      await writeFile(path.join(process.env.CINEMA_QA_DIR, 'qr-normal.txt'), payload)
      await canvas.screenshot({ path: path.join(process.env.CINEMA_QA_DIR, 'qr-normal-rendered.png') })
    }
    await page.getByRole('link', { name: 'Quay lại đơn của tôi' }).click()
    await page.waitForURL(/orders\?tab=UPCOMING&page=1/)
    await page.locator('.orders-card').first().waitFor()
    await capture(page, 'orders-mobile')
    assert.ok(requests.some(q => q.includes('tab=UPCOMING') && q.includes('page=1')))
    assert.equal(await page.locator('.orders-card').count(), 1)
  } finally { await context.close() }
})

test('mobile long Unicode ticket renders one complete QR without horizontal overflow', async () => {
  const longFoods = Array.from({ length: 10 }, (_, i) => ({ name: 'Combo bắp nước tiếng Việt – 海 ' + i + ' – ' + 'Tên món dài '.repeat(8), quantity: 1, price: 11000 }))
  const longSeats = ['A1', 'A2', 'A3', 'A4', 'A5', 'A6', 'F2', 'F10'].map(code => ({ code, type: 'Thường', price: 25000, ticketStatus: 'VALID' }))
  const longPayload = payload.replace('Ghe: F2, F10', 'Ghe: ' + longSeats.map(s => s.code).join(', ')).replace('Combo đôi x1', longFoods.map(f => f.name + ' x1').join('; '))
  const { page, context } = await open({ width: 390, height: 844 }, (route, url) => route.fulfill({ json: url.pathname === '/api/orders/42' ? {
    ...order, presentation: { ...order.presentation, seats: longSeats, foods: longFoods, places: 8, ticketCount: 8, electronicTicket: { code, payload: longPayload } },
  } : {} }))
  try {
    await page.goto(base + '/orders/42', { waitUntil: 'domcontentloaded' })
    await page.getByLabel('Mã QR chung của đơn').waitFor()
    await page.waitForFunction(() => document.querySelector('.orders-qr canvas')?.width > 500)
    const qrBox = await page.getByLabel('Mã QR chung của đơn').boundingBox()
    assert.ok(Math.abs(qrBox.width - qrBox.height) < 1, 'Long QR must remain square on mobile')
    assert.equal(await page.locator('canvas').count(), 1)
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false)
    await capture(page, 'detail-mobile-long')
    if (process.env.CINEMA_QA_DIR) {
      const bytes = await page.getByLabel('Mã QR chung của đơn').evaluate(el => el.toDataURL('image/png').split(',')[1])
      await writeFile(path.join(process.env.CINEMA_QA_DIR, 'qr-long.png'), Buffer.from(bytes, 'base64'))
      await writeFile(path.join(process.env.CINEMA_QA_DIR, 'qr-long.txt'), longPayload)
      await page.getByLabel('Mã QR chung của đơn').screenshot({ path: path.join(process.env.CINEMA_QA_DIR, 'qr-long-rendered.png') })
    }
  } finally { await context.close() }
})

test('list error can retry and empty filter has no fabricated orders', async () => {
  let failed = true
  const { page, context } = await open({ width: 390, height: 844 }, route => route.fulfill(failed ? { status: 503, json: {} } : { json: { items: [], total: 0, page: 0, size: 8, tab: 'ALL' } }))
  try {
    await page.goto(base + '/orders', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor({ timeout: 20000 })
    failed = false
    await page.getByRole('button', { name: 'Thử lại', exact: true }).click()
    await page.getByText('Bạn chưa có đơn đã thanh toán.', { exact: false }).waitFor()
    assert.equal(await page.getByRole('link', { name: 'Xem lịch chiếu', exact: true }).getAttribute('href'), '/showtimes')
    assert.equal(await page.getByRole('navigation', { name: 'Lọc đơn', exact: true }).getByRole('button').count(), 3)
    for (const tab of ['Sắp xem', 'Lịch sử']) {
      await page.getByRole('button', { name: tab, exact: true }).click()
      await page.getByText('Không có đơn đã thanh toán trong mục này.', { exact: false }).waitFor()
    }
    assert.equal(await page.locator('.orders-card').count(), 0)
  } finally { await context.close() }
})

import { before, after, test } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4277', api = process.env.CINEMA_LIVE_NOTICE_API
assert.match(api || '', /^http:\/\/127\.0\.0\.1:\d+$/); assert.notEqual(api, 'http://127.0.0.1:8080')
let browser, server
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4277', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: api, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/notifications-live-4277' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function context(admin = false) {
  const c = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 1440, height: 1000 } }), prefix = admin ? 'CINEMA_LIVE_NOTICE_ADMIN_' : 'CINEMA_LIVE_NOTICE_'
  // Only initial session-cookie bootstrap is intercepted; notifications/CSRF/WebSocket use real backend/test SQL.
  await c.route(api + '/api/auth/refresh', r => r.fulfill({ headers: { 'Access-Control-Allow-Origin': base, 'Access-Control-Allow-Credentials': 'true' }, json: {
    accessToken: process.env[prefix + 'TOKEN'], expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: process.env[prefix + 'FAMILY'],
    user: { accountId: process.env[prefix + 'ACCOUNT'], fullName: admin ? 'Admin fixture' : 'Khách fixture', role: admin ? 'ADMIN' : 'CUSTOMER', email: 'fixture@example.test' },
  } }))
  return c
}
async function shot(page, name) {
  if (!process.env.CINEMA_NOTIFICATIONS_QA_DIR) return
  await mkdir(process.env.CINEMA_NOTIFICATIONS_QA_DIR, { recursive: true }); await page.screenshot({ path: process.env.CINEMA_NOTIFICATIONS_QA_DIR + '/' + name + '.png', fullPage: true })
}
test('stored offline history loads silently; client/admin inbox and real WebSocket read sync work on desktop/mobile', { timeout: 120000 }, async () => {
  const customer = await context(), admin = await context(true), page = await customer.newPage(), second = await customer.newPage(), ap = await admin.newPage()
  const frames = [], errors = []
  for (const p of [page, second, ap]) { p.setDefaultTimeout(15000); p.on('pageerror', e => errors.push(e.message)); p.on('websocket', s => s.on('framereceived', f => frames.push(String(f.payload)))) }
  try {
    await page.goto(base + '/notifications', { waitUntil: 'domcontentloaded' }); await page.locator('.notice-page .notice-items li').waitFor(); assert.equal(await page.locator('.notification-toast').count(), 0)
    await shot(page, 'notifications-client-desktop')
    await page.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).click(); await page.getByRole('dialog', { name: 'Thông báo gần đây' }).locator('li').waitFor(); await shot(page, 'notifications-client-bell'); await page.keyboard.press('Escape')
    await page.setViewportSize({ width: 390, height: 844 }); await shot(page, 'notifications-client-mobile'); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    await second.goto(base + '/notifications', { waitUntil: 'domcontentloaded' }); await second.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).waitFor()
    await page.getByRole('button', { name: 'Đánh dấu tất cả đã đọc', exact: true }).click(); await second.getByRole('button', { name: 'Thông báo, 0 chưa đọc', exact: true }).waitFor()
    for (let i = 0; i < 100 && !frames.some(f => f.startsWith('MESSAGE') && f.includes('"type":"read"')); i++) await delay(50)
    assert.ok(frames.some(f => f.startsWith('MESSAGE') && f.includes('"type":"read"')), 'real private read event must reach browser')
    await second.reload(); await second.getByRole('button', { name: 'Thông báo, 0 chưa đọc', exact: true }).waitFor(); assert.equal(await second.locator('.notification-toast').count(), 0)
    await ap.goto(base + '/admin/notifications', { waitUntil: 'domcontentloaded' }); await ap.locator('.notice-page .notice-items li').waitFor(); await shot(ap, 'notifications-admin-desktop')
    await ap.getByLabel('Nhóm thông báo', { exact: true }).selectOption('REVIEWS'); await ap.locator('.notice-page .notice-items li').waitFor()
    await ap.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).click(); await ap.getByRole('dialog', { name: 'Thông báo gần đây' }).locator('li').waitFor(); await shot(ap, 'notifications-admin-bell')
    assert.equal(await ap.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).count(), 1, 'customer read never changes admin unread')
    assert.deepEqual(errors, [])
  } finally { await customer.close(); await admin.close() }
})

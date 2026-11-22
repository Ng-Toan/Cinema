import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4279'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4279', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_ADMIN_MOVIE_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/audit-api-4279' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
const row = { id: '9007199254740993', occurredAt: '2026-11-08T17:00:00Z', actorId: '2', actorName: 'Admin snapshot', actorKind: 'ADMIN', group: 'NEWS', action: 'NEWS_DELETED', targetType: 'NewsArticle', targetReference: '12', targetName: 'Bài đã xóa', outcome: 'SUCCESS', trace: 'fixture-reference', changes: JSON.stringify({ status: { before: 'DRAFT', after: null }, changed_content: { before: 'Đã thay đổi', after: null } }), legacy: false, targetUrl: null }
async function setup() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } }), page = await context.newPage(), requests = []
  page.setDefaultTimeout(10000)
  let error = false
  await context.route(base + '/api/**', route => {
    const req = route.request(), url = new URL(req.url()); requests.push({ path: url.pathname, method: req.method(), query: Object.fromEntries(url.searchParams) })
    if (url.pathname === '/api/auth/refresh') return route.fulfill({ json: { accessToken: 'fixture', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture', user: { accountId: '2', fullName: 'Admin', role: 'ADMIN' } } })
    if (url.pathname === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture-csrf', headerName: 'X-XSRF-TOKEN' } })
    if (url.pathname === '/api/notifications/summary') return route.fulfill({ json: { unread: 0, throughId: '0' } })
    if (url.pathname.startsWith('/api/admin/audit')) return route.fulfill(error ? { status: 503, json: {} } : { json: url.pathname.endsWith(row.id) ? row : { items: [row], total: 41 } })
    return route.fulfill({ status: 404, json: {} })
  })
  return { context, page, requests, fail: v => { error = v } }
}
test('audit filters and pagination use server API; deleted snapshot is read only and readable', async () => {
  const s = await setup()
  try {
    await s.page.goto(base + '/admin/audit')
    await s.page.getByText('Admin snapshot', { exact: false }).waitFor()
    await s.page.getByLabel('Từ ngày', { exact: true }).fill('2026-11-09')
    await s.page.getByLabel('Đến ngày', { exact: true }).fill('2026-11-09')
    await s.page.getByLabel('Nhóm', { exact: true }).selectOption('NEWS')
    await s.page.getByRole('button', { name: 'Trang sau', exact: true }).click()
    await s.page.waitForFunction(() => document.querySelector('.audit-pagination')?.textContent.includes('Trang 2'))
    assert.ok(s.requests.some(r => r.query.page === '1' && r.query.group === 'NEWS' && r.query.from === '2026-11-09' && r.query.to === '2026-11-09'))
    await s.page.getByRole('button', { name: 'Xem chi tiết', exact: true }).click()
    const panel = s.page.locator('.sheet[open]'); await panel.getByRole('heading', { name: 'Trước / Sau', exact: true }).waitFor()
    assert.equal(await panel.getByRole('link', { name: 'Mở đối tượng liên quan', exact: true }).count(), 0)
    assert.equal(await panel.getByRole('button', { name: /Lưu|Xóa nhật ký|Sửa nhật ký/ }).count(), 0)
    assert.equal(await panel.getByText('Nội dung', { exact: true }).count(), 1)
    assert.ok(s.requests.filter(r => r.path.startsWith('/api/admin/audit')).every(r => r.method === 'GET'))
    await s.page.setViewportSize({ width: 390, height: 844 })
    assert.equal(await s.page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
  } finally { await s.context.close() }
})
test('audit error retries instead of showing demo rows', async () => {
  const s = await setup()
  try {
    s.fail(true); await s.page.goto(base + '/admin/audit'); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor()
    assert.equal(await s.page.getByText('Admin snapshot', { exact: false }).count(), 0)
    s.fail(false); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await s.page.getByText('Admin snapshot', { exact: false }).waitFor()
  } finally { await s.context.close() }
})

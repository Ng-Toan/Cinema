import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4278'
let browser, server
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4278', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/notifications-4278' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
function notice(id) { return { id: String(id), kind: 'REVIEW_DELETED', title: 'Sự kiện ' + id, content: 'Đánh giá đã xóa. <script>window.noticeExecuted=true</script>', targetType: null, targetReference: String(id), category: id % 2 ? 'REVIEWS' : 'TRANSACTIONS', needsAction: id % 4 === 0, readAt: null, createdAt: new Date(Date.now() - (150 - id) * 1000).toISOString() } }
async function setup(admin = false, count = 12) {
  const context = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 390, height: 844 } }), rows = Array.from({ length: count }, (_, i) => notice(i + 1)), sockets = [], requests = []
  let failure = false, active = true
  await context.routeWebSocket('ws://127.0.0.1:4278/ws/seats', socket => {
    const state = { socket, subscription: null }; sockets.push(state)
    socket.onMessage(data => { const frame = String(data); if (frame.startsWith('CONNECT')) socket.send('CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\0'); if (frame.startsWith('SUBSCRIBE')) state.subscription = frame.match(/\nid:([^\n]+)/)?.[1] })
  })
  await context.route(base + '/api/**', async route => {
    const req = route.request(), url = new URL(req.url()), path = url.pathname
    if (path === '/api/auth/refresh' || path === '/api/auth/login') return route.fulfill(active ? { json: { accessToken: 'fixture-memory', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture-family', user: { accountId: '2', fullName: 'Khách kiểm thử', role: admin ? 'ADMIN' : 'CUSTOMER' } } } : { status: 401, json: {} })
    if (path === '/api/auth/logout') { active = false; return route.fulfill({ status: 204 }) }
    if (path === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture-csrf', headerName: 'X-XSRF-TOKEN' } })
    if (path === '/api/notifications/summary') return route.fulfill({ json: { unread: rows.filter(r => !r.readAt).length, throughId: String(rows.at(-1)?.id || '0') } })
    if (path.startsWith('/api/notifications')) {
      requests.push({ path, query: Object.fromEntries(url.searchParams), method: req.method(), body: req.postDataJSON() })
      if (failure) return route.fulfill({ status: 503, json: {} })
      if (req.method() === 'POST') {
        assert.equal(req.headers()['x-xsrf-token'], 'fixture-csrf')
        const body = req.postDataJSON(), id = path.match(/\/notifications\/(\d+)\/read/)?.[1]
        rows.forEach(r => { if (!r.readAt && (id ? r.id === id : BigInt(r.id) <= BigInt(body.throughId))) r.readAt = new Date().toISOString() })
        return route.fulfill({ json: { unread: rows.filter(r => !r.readAt).length, throughId: rows.at(-1)?.id || '0' } })
      }
      const unread = url.searchParams.get('unread') === 'true', group = url.searchParams.get('group') || 'ALL', page = Number(url.searchParams.get('page')), size = Number(url.searchParams.get('size'))
      const filtered = [...rows].reverse().filter(r => (!unread || !r.readAt) && (group === 'ALL' || group === 'ACTION' ? group !== 'ACTION' || r.needsAction : r.category === group))
      return route.fulfill({ json: { items: filtered.slice(page * size, (page + 1) * size), total: filtered.length, unread: rows.filter(r => !r.readAt).length, throughId: rows.at(-1)?.id || '0', page, size } })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  const page = await context.newPage(); page.setDefaultTimeout(15000)
  function event(id) { for (const s of sockets) if (s.subscription) { const body = JSON.stringify({ eventId: id, type: 'new', actor: '99', createdAt: new Date(Date.now() + 100).toISOString() }); s.socket.send(`MESSAGE\nsubscription:${s.subscription}\nmessage-id:${id}\ndestination:/user/queue/notifications\ncontent-type:application/json\n\n${body}\0`) } }
  return { context, page, rows, requests, event, sockets, fail: value => { failure = value } }
}
test('homepage bell keeps its white popup heading and actions inside the panel on desktop and mobile', async () => {
  const s = await setup(false, 2)
  try {
    await s.page.goto(base + '/')
    for (const [width, scrolled] of [[1440, false], [1440, true], [390, false], [390, true]]) {
      await s.page.setViewportSize({ width, height: 900 })
      await s.page.locator('.cinema-site-header').evaluate((el, value) => el.classList.toggle('is-scrolled', value), scrolled)
      await s.page.getByRole('button', { name: 'Thông báo, 2 chưa đọc', exact: true }).click()
      const popup = s.page.getByRole('dialog', { name: 'Thông báo gần đây', exact: true })
      await popup.locator('.notice-items li').first().waitFor()
      const layout = await popup.evaluate(el => {
        const box = el.getBoundingClientRect(), heading = el.querySelector('.notice-dropdown-heading'), actions = el.querySelector('.notice-dropdown-actions')
        const h = heading.getBoundingClientRect(), a = actions.getBoundingClientRect()
        return { background: getComputedStyle(el).backgroundColor, headingBackground: getComputedStyle(heading).backgroundColor, actionsBackground: getComputedStyle(actions).backgroundColor, contained: h.top >= box.top && h.left >= box.left && h.right <= box.right && a.bottom <= box.bottom, visible: box.left >= 0 && box.right <= innerWidth }
      })
      assert.equal(layout.background, 'rgb(255, 255, 255)')
      assert.equal(layout.headingBackground, 'rgb(255, 255, 255)')
      assert.equal(layout.actionsBackground, 'rgb(255, 255, 255)')
      assert.equal(layout.contained, true)
      assert.equal(layout.visible, true)
      await popup.evaluate(el => el.dispatchEvent(new Event('scroll')))
      assert.equal(await popup.count(), 1)
      await s.page.evaluate(() => window.dispatchEvent(new Event('scroll')))
      await popup.waitFor({ state: 'hidden' })
    }
  } finally { await s.context.close() }
})

test('bell limits preview to five, handles 99+, duplicate events and mark-all snapshot without swallowing new rows', async () => {
  const s = await setup(false, 130)
  try {
    await s.page.goto(base + '/notifications'); const bell = s.page.getByRole('button', { name: 'Thông báo, 130 chưa đọc', exact: true }); await bell.waitFor()
    assert.equal(await bell.innerText(), '99+'); await bell.click()
    const popup = s.page.getByRole('dialog', { name: 'Thông báo gần đây', exact: true }); await popup.locator('.notice-items li').first().waitFor(); assert.equal(await popup.locator('li').count(), 5)
    s.rows.push(notice(131)); await popup.getByRole('button', { name: 'Đánh dấu tất cả đã đọc', exact: true }).click()
    await s.page.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).waitFor()
    assert.equal(s.requests.find(r => r.path.endsWith('/read-all')).body.throughId, '130')
    assert.equal(s.rows.at(-1).readAt, null)
    await s.page.keyboard.press('Escape'); assert.equal(await bell.count(), 0)
    s.event('repeat-1'); s.event('repeat-1'); await s.page.waitForTimeout(200)
    assert.equal(await s.page.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).count(), 1)
    assert.equal(await s.page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
  } finally { await s.context.close() }
})
test('admin group and server pagination work; deleted-event snapshots are inert and do not navigate to missing objects', async () => {
  const s = await setup(true, 24)
  try {
    await s.page.goto(base + '/admin/notifications'); await s.page.locator('.notice-page .notice-items li').first().waitFor()
    await s.page.getByLabel('Nhóm thông báo', { exact: true }).selectOption('ACTION'); await s.page.waitForFunction(() => document.querySelectorAll('.notice-page .notice-items li').length === 6)
    assert.ok(s.requests.some(r => r.query.group === 'ACTION'))
    await s.page.getByLabel('Nhóm thông báo', { exact: true }).selectOption('ALL'); await s.page.getByRole('button', { name: 'Trang sau', exact: true }).click()
    await s.page.waitForFunction(() => document.querySelector('.notice-pagination')?.textContent.includes('Trang 2'))
    assert.ok(s.requests.some(r => r.query.page === '1'))
    await s.page.locator('.notice-page .notice-items button').first().click(); await s.page.locator('.swal2-popup').waitFor()
    assert.equal(new URL(s.page.url()).pathname, '/admin/notifications'); assert.equal(await s.page.evaluate(() => window.noticeExecuted), undefined)
    assert.match(await s.page.locator('.swal2-html-container').innerText(), /Đánh giá đã xóa/)
    await s.page.locator('.swal2-confirm').click()
  } finally { await s.context.close() }
})
test('read state converges across tabs, reload history stays silent and logout removes private notification UI', async () => {
  const s = await setup(false, 2)
  try {
    const second = await s.context.newPage(); await s.page.goto(base + '/notifications'); await second.goto(base + '/notifications')
    await second.getByRole('button', { name: 'Thông báo, 2 chưa đọc', exact: true }).waitFor(); assert.equal(await second.locator('.notification-toast').count(), 0)
    await s.page.getByRole('button', { name: 'Đánh dấu tất cả đã đọc', exact: true }).click()
    await second.getByRole('button', { name: 'Thông báo, 0 chưa đọc', exact: true }).waitFor()
    await second.reload(); await second.getByRole('button', { name: 'Thông báo, 0 chưa đọc', exact: true }).waitFor(); assert.equal(await second.locator('.notification-toast').count(), 0)
    await s.page.getByRole('button', { name: 'Đăng xuất', exact: true }).click(); await s.page.locator('.notice-bell').waitFor({ state: 'detached' })
    assert.equal(await s.page.locator('.notice-bell').count(), 0)
  } finally { await s.context.close() }
})
test('API error retries without demo fallback and read failure keeps the dropdown open', async () => {
  const s = await setup(false, 1)
  try {
    s.fail(true); await s.page.goto(base + '/notifications'); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor()
    s.fail(false); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await s.page.locator('.notice-page .notice-items li').waitFor()
    await s.page.getByRole('button', { name: 'Thông báo, 1 chưa đọc', exact: true }).click(); const popup = s.page.getByRole('dialog', { name: 'Thông báo gần đây' }); await popup.locator('li').waitFor(); s.fail(true)
    await popup.locator('.notice-items button').click(); await popup.getByRole('alert').waitFor(); assert.equal(await popup.isVisible(), true)
  } finally { await s.context.close() }
})

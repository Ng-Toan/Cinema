import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'

const base = 'http://127.0.0.1:4196', api = 'http://127.0.0.1:4197'
const servers = []
let browser
async function start(url, source) {
  const server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', new URL(url).port, '--strictPort'], { stdio: 'ignore', env: { ...process.env,...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'demo', VITE_CINEMA_ADMIN_DATA_SOURCE: source, CINEMA_VITE_CACHE_DIR: `node_modules/.tmp/admin-${source}` } })
  servers.push(server)
  for (let i = 0; i < 150; i++) {
    try { if ((await fetch(url)).ok) return } catch { /* starting */ }
    if (server.exitCode !== null) throw new Error('Admin server exited')
    await delay(100)
  }
  throw new Error('Admin server did not start')
}
before(async () => { await start(base, 'mock'); await start(api, 'api'); browser = await chromium.launch({ headless: true }) })
after(async () => { await browser?.close(); servers.forEach(s => s.kill()) })

test('all admin routes, refund navigation, popovers, reload, browser history and responsive containment', async () => {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' })
  const errors = [], calls = []
  page.on('pageerror', e => errors.push(e.message))
  await page.route('**://*/api/**', route => { calls.push(route.request().url()); return route.abort() })
  try {
    const routes = ['dashboard','reports','movies','showtimes','rooms','foods','bookings','tickets','payments','refunds','accounts','news','reviews','notifications','audit']
    for (const route of routes) {
      await page.goto(base + '/admin/' + route)
      await page.locator('.cinema-admin main h1').waitFor()
      assert.equal(await page.getByRole('button', { name: 'Tải lại dữ liệu trang', exact: true }).count(), 1, route)
      assert.ok(!(await page.locator('body').innerText()).includes('Sự kiện & hàng đợi'))
    }
    await page.goto(base + '/admin/refunds')
    await page.locator('tbody tr').first().waitFor()
    await page.getByRole('button', { name: 'Mở thông báo', exact: true }).click()
    const popup = page.getByRole('dialog', { name: 'Thông báo gần đây', exact: true })
    await popup.waitFor()
    const dates = await popup.locator('article[data-timestamp]').evaluateAll(nodes => nodes.map(n => Date.parse(n.dataset.timestamp)))
    assert.deepEqual(dates, [...dates].sort((a,b) => b-a))
    assert.equal(new URL(page.url()).pathname, '/admin/refunds')
    await page.keyboard.press('Escape'); await popup.waitFor({ state: 'hidden' })
    await page.evaluate(() => { window.__reloadProbe = true })
    await page.getByRole('button', { name: 'Tải lại dữ liệu trang', exact: true }).click()
    await page.waitForFunction(() => !window.__reloadProbe)
    await page.locator('tbody tr').first().waitFor()
    assert.equal(new URL(page.url()).pathname, '/admin/refunds')
    await page.locator('.sidebar').getByRole('link', { name: 'Tin tức', exact: true }).click()
    await page.locator('main h1').waitFor()
    await page.goBack(); await page.locator('tbody tr').first().waitFor()
    assert.equal(new URL(page.url()).pathname, '/admin/refunds')
    await page.goForward(); await page.getByRole('heading', { name: 'Tin tức', exact: true }).waitFor()
    for (const width of [360,768,1440]) {
      await page.setViewportSize({ width, height: 900 })
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), `overflow ${width}`)
    }
    await page.goto(base + '/admin/events'); await page.getByRole('heading', { name: 'Không tìm thấy trang', exact: true }).waitFor()
    assert.deepEqual(calls, [])
    assert.deepEqual(errors, [])
  } finally { await page.close() }
})

test('admin source API never falls back to mock or grants a customer session admin privileges', async () => {
  const page = await browser.newPage()
  try {
    await page.goto(api + '/admin')
    await page.getByRole('heading', { name: 'Admin API chưa được kết nối', exact: true }).waitFor()
    assert.equal(await page.locator('.sidebar').count(), 0)
    assert.equal(await page.evaluate(() => Object.keys(sessionStorage).length), 0)
  } finally { await page.close() }
})

test('wide editor, Vietnamese save/cancel/delete alerts and fullscreen mobile editor', async () => {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' })
  try {
    await page.goto(base + '/admin/news')
    await page.getByRole('button', { name: 'Thêm bài viết', exact: true }).click()
    const editor = page.locator('dialog.sheet')
    await editor.waitFor()
    const panel = await editor.boundingBox()
    assert.ok(panel.width > 1440 / 2)
    await editor.dispatchEvent('pointerdown', { button: 0, clientX: panel.x + 2, clientY: panel.y + panel.height - 2 })
    await editor.dispatchEvent('click', { detail: 1, clientX: panel.x + 2, clientY: panel.y + panel.height - 2 })
    assert.ok(await editor.isVisible())
    await page.mouse.click(panel.x / 2, panel.y + panel.height / 2)
    await editor.waitFor({ state: 'hidden' })
    await page.getByRole('button', { name: 'Thêm bài viết', exact: true }).click()
    await page.getByLabel('Tiêu đề', { exact: false }).fill('Bài kiểm thử local')
    await page.getByLabel('Nội dung bài viết', { exact: false }).fill('Chỉ dữ liệu trong bộ nhớ, không gửi API.')
    await page.getByRole('button', { name: 'Lưu bản nháp', exact: true }).click()
    await page.locator('.swal2-popup').waitFor()
    await page.locator('.swal2-cancel').click()
    assert.equal(await editor.isVisible(), true)
    await page.getByRole('button', { name: 'Lưu bản nháp', exact: true }).click()
    await page.locator('.swal2-confirm').click()
    await editor.waitFor({ state: 'hidden' })
    await page.locator('.table-toolbar input').fill('Bài kiểm thử local')
    await page.locator('tbody').getByRole('button', { name: /^Xóa / }).click()
    await page.locator('.swal2-confirm').click()
    await page.getByRole('heading', { name: 'Đã xóa!', exact: true }).waitFor()
    await page.locator('.swal2-confirm').click()
    await page.getByRole('heading', { name: 'Không có dữ liệu phù hợp', exact: true }).waitFor()
    await page.setViewportSize({ width: 360, height: 800 })
    await page.getByRole('button', { name: 'Thêm bài viết', exact: true }).click()
    await editor.waitFor()
    assert.ok(Math.abs((await editor.boundingBox()).width - 360) <= 1)
    await page.keyboard.press('Escape'); await editor.waitFor({ state: 'hidden' })
  } finally { await page.close() }
})

test('admin CSS and theme do not leak into customer routes after SPA navigation', async () => {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  try {
    await page.goto(base + '/news'); await page.locator('main h1').waitFor()
    const before = await page.locator('main h1').evaluate(n => ({ font: getComputedStyle(n).fontFamily, size: getComputedStyle(n).fontSize, color: getComputedStyle(n).color }))
    await page.goto(base + '/admin'); await page.locator('.metrics,.metric').first().waitFor()
    await page.getByRole('button', { name: 'Chuyển giao diện tối', exact: true }).click()
    await page.getByRole('link', { name: 'Về website khách hàng', exact: true }).click()
    await page.locator('#posterTrack .poster').first().waitFor()
    assert.equal(await page.locator('.cinema-admin').count(), 0)
    await page.getByRole('navigation', { name: 'Điều hướng chính', exact: true }).getByRole('link', { name: 'Tin tức', exact: true }).click()
    await page.waitForURL(base + '/news')
    await page.locator('.customer-app main h1').waitFor()
    const after = await page.locator('main h1').evaluate(n => ({ font: getComputedStyle(n).fontFamily, size: getComputedStyle(n).fontSize, color: getComputedStyle(n).color }))
    assert.deepEqual(after, before)
    assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), undefined)
  } finally { await page.close() }
})

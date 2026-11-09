// Only launched by NewsIntegrationTests against its isolated SQL Server-backed backend.
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir, readFile } from 'node:fs/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4268', api = process.env.CINEMA_LIVE_NEWS_API
assert.ok(api?.match(/^http:\/\/127\.0\.0\.1:\d+$/), 'Must use the backend fixture supplied by NewsIntegrationTests')
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4268', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: api, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/news-live-4268' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
async function shot(page, name) {
  if (!process.env.CINEMA_NEWS_QA_DIR) return
  await mkdir(process.env.CINEMA_NEWS_QA_DIR, { recursive: true })
  const y = await page.evaluate(() => scrollY)
  for (const img of await page.locator('.news-app img').all()) { await img.scrollIntoViewIfNeeded(); await img.evaluate(el => el.decode()) }
  await page.evaluate(y => window.scrollTo(0, y), y)
  await page.screenshot({ path: process.env.CINEMA_NEWS_QA_DIR + '/' + name + '.png', fullPage: true })
}
test('public browser reads real seeded API, filters and opens a slug on desktop/mobile', { timeout: 90000 }, async () => {
  const context = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 1440, height: 1000 } })
  const page = await context.newPage(); page.setDefaultTimeout(12000)
  const errors = []; page.on('pageerror', e => errors.push(e.message))
  try {
    const seed = await (await fetch(api + '/api/news')).json()
    assert.equal(seed.featured.length, 3); assert.equal(seed.total, 7)
    await page.goto(base + '/news', { waitUntil: 'domcontentloaded' })
    await page.locator('.news-grid-api .news-item').first().waitFor()
    assert.equal(await page.locator('.news-spotlight .news-item').count(), 3)
    const links = await page.locator('.news-app h2 a').evaluateAll(nodes => nodes.map(a => a.getAttribute('href')))
    assert.equal(new Set(links).size, links.length)
    await shot(page, 'news-desktop-live')
    await page.setViewportSize({ width: 768, height: 1024 })
    assert.equal(await page.locator('.news-grid-api').evaluate(node => getComputedStyle(node).gridTemplateColumns.split(' ').length), 2)
    await shot(page, 'news-tablet-live')
    await page.setViewportSize({ width: 1440, height: 1000 })
    await page.getByRole('button', { name: 'Trang sau', exact: true }).click()
    await page.waitForFunction(() => document.querySelectorAll('.news-grid-api .news-item').length === 1)
    await page.getByRole('button', { name: 'Tin điện ảnh', exact: true }).click()
    await page.waitForURL(/category=MOVIES/)
    await page.locator('.news-spotlight .news-item').first().waitFor()
    const href = await page.locator('.news-spotlight h2 a').first().getAttribute('href')
    await page.goto(base + href, { waitUntil: 'domcontentloaded' })
    await page.locator('.news-reading .news-body h2').first().waitFor()
    assert.ok(await page.locator('.news-body p').count() >= 3)
    assert.ok(await page.locator('#related-news').count() === 1)
    await shot(page, 'news-detail-desktop-live')
    await page.setViewportSize({ width: 390, height: 844 }); await shot(page, 'news-detail-mobile-live')
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    await page.goto(base + '/news', { waitUntil: 'domcontentloaded' }); await page.locator('.news-grid-api .news-item').first().waitFor()
    await shot(page, 'news-mobile-live')
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    assert.deepEqual(errors, [])
  } finally { await context.close() }
})

test('admin uploads via existing storage and creates, publishes, hides through real APIs', { timeout: 90000 }, async () => {
  const context = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 1440, height: 1000 } })
  // Identity bootstrap only is supplied from the real test session; all news/image/CSRF calls hit the backend.
  await context.route(api + '/api/auth/refresh', route => route.fulfill({ headers: { 'Access-Control-Allow-Origin': base, 'Access-Control-Allow-Credentials': 'true' }, json: {
    accessToken: process.env.CINEMA_LIVE_NEWS_TOKEN, expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: process.env.CINEMA_LIVE_NEWS_FAMILY,
    user: { accountId: process.env.CINEMA_LIVE_NEWS_ACCOUNT, fullName: 'Admin fixture', email: 'fixture@example.test', role: 'ADMIN' },
  } }))
  const page = await context.newPage(); page.setDefaultTimeout(15000)
  const slug = 'live-news-' + Date.now(), title = 'Bài kiểm thử luồng biên tập Cinema'
  const save = async () => {
    await page.getByRole('button', { name: 'Lưu bài viết', exact: true }).click()
    await page.locator('.swal2-popup').getByRole('button', { name: 'Lưu bài', exact: true }).click()
    await page.locator('.sheet[open]').waitFor({ state: 'detached' })
    await page.locator('tr').filter({ hasText: title }).waitFor()
  }
  const edit = async () => { await page.locator('tr').filter({ hasText: title }).getByRole('button', { name: 'Xem / sửa', exact: true }).click(); await page.locator('.sheet[open]').waitFor() }
  try {
    await page.goto(base + '/admin/news', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Tạo bài viết', exact: true }).waitFor()
    await page.locator('.admin-news tbody tr').first().waitFor()
    await shot(page, 'news-admin-live')
    await page.getByRole('button', { name: 'Tạo bài viết', exact: true }).click()
    await page.getByLabel('Tiêu đề', { exact: true }).fill(title)
    await page.getByLabel('Slug', { exact: false }).fill(slug)
    await page.getByLabel('Mô tả ngắn', { exact: true }).fill('Bài kiểm thử chỉ nằm trong database test cô lập.')
    await page.getByLabel('Nội dung', { exact: true }).fill('## Hẹn cùng điện ảnh\n\nNội dung **được định dạng** an toàn.\n\n- Đọc lịch chiếu\n- Chọn một buổi hẹn\n\n[Lịch chiếu](/showtimes)')
    await page.getByLabel('Ảnh bìa JPEG/PNG').setInputFiles({ name: 'cover.jpg', mimeType: 'image/jpeg', buffer: await readFile(new URL('../public/homepage/assets/poster-1.jpg', import.meta.url)) })
    await page.locator('.news-admin-cover img').waitFor()
    await page.getByRole('button', { name: 'Xem trước', exact: true }).click()
    await page.locator('.news-admin-preview strong').getByText('được định dạng', { exact: true }).waitFor()
    await shot(page, 'news-editor-live')
    await save()
    assert.equal((await fetch(api + '/api/news/' + slug)).status, 404)
    await edit(); await page.getByLabel('Trạng thái bài viết', { exact: true }).selectOption('PUBLISHED')
    await page.getByLabel('Bài nổi bật (thay bài nổi bật hiện tại)', { exact: true }).check()
    await save()
    const published = await (await fetch(api + '/api/news/' + slug)).json()
    assert.equal(published.article.featured, true)
    assert.equal((await fetch(api + published.article.imageUrl)).status, 200)
    await edit(); await page.getByLabel('Trạng thái bài viết', { exact: true }).selectOption('HIDDEN'); await save()
    assert.equal((await fetch(api + '/api/news/' + slug)).status, 404)
  } finally { await context.close() }
})

import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4269'
let server, browser
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4269', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_CATALOGUE_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/news-api-4269' } })
  for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
const card = (id, category = 'MOVIES') => ({ id: String(id), title: 'Bài điện ảnh ' + id, slug: 'bai-' + id, category, summary: 'Một câu chuyện điện ảnh tiếng Việt.', imageUrl: '/broken-cover.jpg', status: 'PUBLISHED', publishedAt: '2026-11-08T03:00:00Z', updatedAt: '2026-11-08T03:00:00Z', featured: id === 1, version: '0' })
async function open(handle) {
  const context = await browser.newContext({ reducedMotion: 'reduce', viewport: { width: 390, height: 844 } })
  await context.route('**/api/**', route => {
    const url = new URL(route.request().url())
    if (!url.pathname.startsWith('/api/')) return route.continue()
    if (url.pathname === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture', headerName: 'X-XSRF-TOKEN' } })
    if (url.pathname === '/api/auth/refresh') return route.fulfill({ status: 401, json: {} })
    return handle(route, url)
  })
  const page = await context.newPage(); page.setDefaultTimeout(12000)
  return { page, context }
}
test('API filters/page requests stay server-driven and broken images have a fallback', async () => {
  const requests = []
  const { page, context } = await open((route, url) => {
    requests.push(url.search)
    return route.fulfill({ json: { featured: [card(1), card(2), card(3)], items: [card(url.searchParams.get('page') === '1' ? 5 : 4)], total: 7, page: Number(url.searchParams.get('page')), size: 6 } })
  })
  try {
    await page.goto(base + '/news', { waitUntil: 'domcontentloaded' })
    await page.getByRole('heading', { name: 'Bài điện ảnh 4', exact: true }).waitFor()
    await page.locator('.news-item [role="img"]').first().waitFor()
    await page.getByRole('button', { name: 'Trang sau', exact: true }).click()
    await page.getByRole('heading', { name: 'Bài điện ảnh 5', exact: true }).waitFor()
    const filtered = page.waitForResponse(r => r.url().includes('category=INSIGHTS') && r.url().includes('page=0'))
    await page.getByRole('button', { name: 'Góc điện ảnh', exact: true }).click()
    await filtered
    assert.ok(requests.some(q => q.includes('category=INSIGHTS') && q.includes('page=0')))
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
  } finally { await context.close() }
})
test('error retry and empty API never substitute demo articles', async () => {
  let failed = true
  const { page, context } = await open(route => route.fulfill(failed ? { status: 503, json: {} } : { json: { featured: [], items: [], total: 0, page: 0, size: 6 } }))
  try {
    await page.goto(base + '/news', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor({ timeout: 20000 })
    failed = false; await page.getByRole('button', { name: 'Thử lại', exact: true }).click()
    await page.getByText('Chưa có bài viết trong mục này.', { exact: true }).waitFor()
    assert.equal(await page.locator('.news-item').count(), 0)
  } finally { await context.close() }
})
test('legacy hostile HTML/links are rendered as inert text and missing slugs return a clear state', async () => {
  const { page, context } = await open((route, url) => url.pathname.endsWith('/missing') ? route.fulfill({ status: 404, json: {} }) : route.fulfill({ json: { article: card(1), content: '## Đề mục\n\n**Đậm** và [lịch](/showtimes).\n\n<script>window.newsXss=1</script>\n\n[x](javascript:alert(1))\n\n<img src=x onerror=window.newsXss=2>', related: [] } }))
  try {
    await page.goto(base + '/news/bai-1', { waitUntil: 'domcontentloaded' })
    await page.locator('.news-body strong').waitFor()
    assert.equal(await page.locator('.news-body script,.news-body img,.news-body a[href^="javascript:"]').count(), 0)
    assert.equal(await page.evaluate(() => window.newsXss), undefined)
    assert.equal(await page.locator('.news-body a[href="/showtimes"]').count(), 1)
    await page.goto(base + '/news/missing', { waitUntil: 'domcontentloaded' })
    await page.getByRole('heading', { name: 'Bài viết không tồn tại hoặc chưa công bố' }).waitFor()
  } finally { await context.close() }
})

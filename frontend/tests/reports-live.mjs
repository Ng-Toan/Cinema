import { test } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
test('overview, report tabs, filtered links and real XLSX read SQL Server fixtures', async () => {
  const base = 'http://127.0.0.1:4281', api = process.env.CINEMA_REPORTS_API, report = process.env.CINEMA_REPORTS_QA_DIR
  const server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4281', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_ADMIN_MOVIE_SOURCE: 'api', VITE_API_BASE_URL: api, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/reports-live-4281' } })
  let browser
  try {
    for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
    browser = await chromium.launch({ headless: true }); const context = await browser.newContext({ viewport: { width: 1440, height: 1100 }, acceptDownloads: true })
    await context.route(api + '/api/auth/refresh', r => r.fulfill({ json: { accessToken: process.env.CINEMA_REPORTS_TOKEN, expiresAt: new Date(Date.now() + 250000).toISOString(), sessionFamily: process.env.CINEMA_REPORTS_FAMILY, user: { accountId: process.env.CINEMA_REPORTS_ACCOUNT, fullName: 'Admin báo cáo', role: 'ADMIN' } } }))
    const page = await context.newPage(), errors = []; page.setDefaultTimeout(20000); page.on('pageerror', e => errors.push(e.message))
    const capture = async name => { if (report) { await mkdir(report, { recursive: true }); await page.screenshot({ path: path.join(report, name + '.png'), fullPage: true }) } }
    await page.goto(base + '/admin'); await page.getByText('2030-11-10', { exact: false }).first().waitFor(); assert.equal(await page.locator('.activity-rail').count(), 0)
    await page.getByText('Đơn hủy hôm nay: 1', { exact: true }).waitFor()
    await page.getByText('Vé vô hiệu do hủy hôm nay: 1 vé · 2 chỗ', { exact: true }).waitFor()
    await page.getByRole('button', { name: 'Đã kết thúc / Hủy', exact: true }).click(); await page.locator('.report-overview-grid tbody tr').first().waitFor(); await capture('overview-desktop')
    await page.locator('.report-overview-grid tbody a').first().click(); await page.waitForURL(/\/admin\/showtimes\?.*id=/); await page.locator('.sheet[open]').waitFor()
    await page.goto(base + '/admin/reports?from=2030-11-09&to=2030-11-10&tab=cash'); await page.locator('.metric').filter({ hasText: 'Tổng thu' }).getByText('720.000 ₫', { exact: true }).waitFor(); await capture('reports-cash-desktop')
    const downloaded = page.waitForEvent('download'); await page.getByRole('button', { name: 'Xuất Excel', exact: true }).click(); const file = await downloaded; assert.match(file.suggestedFilename(), /\.xlsx$/); if (report) await file.saveAs(path.join(report, 'cash-live.xlsx'))
    await page.getByRole('tab', { name: 'Phim & suất chiếu', exact: true }).click(); await page.getByRole('heading', { name: 'Bán vé theo phim', exact: true }).waitFor(); await capture('reports-sales-desktop')
    await page.getByText('Vé vô hiệu do hủy trong kỳ:', { exact: false }).waitFor()
    const activity = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Hoạt động đơn và vé theo kỳ' }) }).last()
    assert.deepEqual(await activity.locator('tbody tr').last().locator('td').allTextContents(), ['2030-11-10', '0', '0', '0', '1', '1', '2'])
    await page.getByRole('button', { name: 'Vận hành · theo ngày chiếu', exact: true }).click(); await page.getByRole('heading', { name: 'Vận hành suất chiếu', exact: true }).waitFor(); await capture('reports-shows-desktop')
    await page.getByRole('tab', { name: 'Bắp & nước', exact: true }).click(); await page.getByText('130.000 ₫', { exact: false }).first().waitFor(); await capture('reports-foods-desktop')
    await page.setViewportSize({ width: 390, height: 844 }); await page.waitForTimeout(400); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false); await capture('reports-mobile')
    await page.goto(base + '/admin'); await page.locator('.metric').first().waitFor(); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false); await capture('overview-mobile')
    assert.deepEqual(errors, [])
  } finally { await browser?.close(); server.kill() }
})

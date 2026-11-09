import { test } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
test('live audit inbox reads committed SQL data and its snapshot drawer', async () => {
  const base = 'http://127.0.0.1:4280', api = process.env.CINEMA_LIVE_AUDIT_API
  assert.ok(api)
  const server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4280', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_API_BASE_URL: api, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/audit-live-4280' } })
  let browser
  try {
    for (let i = 0; i < 150; i++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
    browser = await chromium.launch({ headless: true }); const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
    await context.route(api + '/api/auth/refresh', r => r.fulfill({ json: { accessToken: process.env.CINEMA_LIVE_AUDIT_TOKEN, expiresAt: new Date(Date.now() + 250000).toISOString(), sessionFamily: process.env.CINEMA_LIVE_AUDIT_FAMILY, user: { accountId: process.env.CINEMA_LIVE_AUDIT_ACCOUNT, fullName: 'Admin kiểm thử', role: 'ADMIN' } } }))
    const page = await context.newPage(), errors = []; page.on('pageerror', e => errors.push(e.message)); page.setDefaultTimeout(15000)
    await page.goto(base + '/admin/audit')
    await page.getByLabel('Tên người / mã, ID đối tượng', { exact: true }).fill(process.env.CINEMA_LIVE_AUDIT_ACCOUNT)
    await page.getByText('Tên bài kiểm thử', { exact: false }).first().waitFor()
    const report = process.env.CINEMA_AUDIT_QA_DIR
    if (report) { await mkdir(report, { recursive: true }); await page.screenshot({ path: path.join(report, 'audit-desktop.png'), fullPage: true }) }
    await page.getByRole('button', { name: 'Xem chi tiết', exact: true }).first().click()
    const panel = page.locator('.sheet[open]'); await panel.getByRole('heading', { name: 'Trước / Sau', exact: true }).waitFor()
    assert.equal(await panel.getByText('Nội dung riêng tư không được ghi audit', { exact: false }).count(), 0)
    if (report) await page.screenshot({ path: path.join(report, 'audit-detail.png'), fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 }); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    if (report) await page.screenshot({ path: path.join(report, 'audit-mobile.png'), fullPage: true })
    assert.deepEqual(errors, [])
  } finally { await browser?.close(); server.kill() }
})

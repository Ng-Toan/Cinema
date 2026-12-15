import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { mkdir } from 'node:fs/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'

const port = process.env.CINEMA_CHAT_TEST_PORT || '4286'
const base = 'http://127.0.0.1:' + port
let browser, server

before(async () => {
  server = spawn(
    process.execPath,
    ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', port, '--strictPort'],
    {
      stdio: 'ignore',
      env: {
        ...process.env,
        ...testEnvironment,
        VITE_CINEMA_AUTH_SOURCE: 'api',
        VITE_CINEMA_CHAT_ENABLED: 'true',
        VITE_API_BASE_URL: base,
        CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/chat-' + port,
      },
    },
  )
  for (let i = 0; i < 150; i++) {
    try { if ((await fetch(base)).ok) break } catch { /* starting */ }
    await delay(100)
  }
  browser = await chromium.launch({ headless: true })
})

after(async () => {
  await browser?.close()
  server?.kill()
})

async function fixture({ enabled = true, role = null, mobile = false, replyHandler = null } = {}) {
  const context = await browser.newContext({
    viewport: mobile ? { width: 390, height: 844 } : { width: 1440, height: 900 },
    reducedMotion: 'reduce',
  })
  const calls = []
  await context.route('**/api/**', route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    if (!path.startsWith('/api/')) return route.continue()
    calls.push({ method: req.method(), path, headers: req.headers(), body: req.postDataJSON?.() })
    if (path === '/api/auth/csrf') return route.fulfill({ json: { token: 'chat-csrf-token', headerName: 'X-XSRF-TOKEN' } })
    if (path === '/api/auth/refresh') {
      if (!role) return route.fulfill({ status: 401, json: {} })
      return route.fulfill({
        json: {
          accessToken: 'chat-test-token',
          expiresAt: new Date(Date.now() + 900000).toISOString(),
          sessionFamily: 'chat-family',
          user: {
            accountId: role === 'ADMIN' ? '1' : '101',
            fullName: role === 'ADMIN' ? 'Quản trị viên' : 'Khách Cinema',
            email: role === 'ADMIN' ? 'admin@example.test' : 'guest@example.test',
            role,
            hasPassword: true,
            googleLinked: false,
            emailVerified: true,
            avatarUrl: null,
            phone: null,
            dateOfBirth: null,
            profileVersion: 1,
          },
        },
      })
    }
    if (path === '/api/auth/google/capability') return route.fulfill({ json: { enabled: false } })
    if (path === '/api/notifications/summary') return route.fulfill({ json: { unread: 0, throughId: '0' } })
    if (path === '/api/notifications') return route.fulfill({ json: { items: [], total: 0, unread: 0, throughId: '0', page: 0, size: 10 } })
    if (path === '/api/chat/capability') return route.fulfill({ json: { enabled } })
    if (path === '/api/chat' && req.method() === 'POST') {
      if (replyHandler) return replyHandler(route, req)
      return route.fulfill({
        json: {
          reply: '- **Thanh Gươm Diệt Quỷ** đang chiếu hôm nay.\n- Vé Thường 80.000 đ, VIP 100.000 đ.',
          links: [
            { label: 'Lịch chiếu hôm nay', to: '/showtimes' },
            { label: 'Liên kết xấu bị chặn', to: 'https://evil.example.test' },
            { label: 'JS bị chặn', to: 'javascript:alert(1)' },
          ],
          suggestions: ['Phim sắp chiếu nổi bật'],
        },
      })
    }
    return route.fulfill({ status: 404, json: {} })
  })
  const page = await context.newPage()
  page.setDefaultTimeout(15000)
  return { context, page, calls }
}

async function shot(page, name) {
  if (!process.env.CINEMA_CHAT_QA_DIR) return
  await mkdir(process.env.CINEMA_CHAT_QA_DIR, { recursive: true })
  await page.screenshot({ path: `${process.env.CINEMA_CHAT_QA_DIR}/${name}.png` })
}

test('hides widget when disabled and never renders on /admin', async () => {
  const disabled = await fixture({ enabled: false })
  try {
    await disabled.page.goto(base + '/info/about')
    await disabled.page.locator('main').waitFor()
    await delay(300)
    assert.equal(await disabled.page.locator('.cinema-chat-launcher').count(), 0)
  } finally {
    await disabled.context.close()
  }

  const admin = await fixture({ enabled: true, role: 'ADMIN' })
  try {
    await admin.page.goto(base + '/admin')
    await admin.page.locator('.cinema-admin').waitFor()
    await delay(300)
    assert.equal(await admin.page.locator('.cinema-chat-root').count(), 0)
  } finally {
    await admin.context.close()
  }
})

test('guest chat sends CSRF, filters unsafe links, blocks XSS, persists sessionStorage and resets cleanly', async () => {
  const { context, page, calls } = await fixture({
    enabled: true,
    role: null,
    replyHandler: (route, req) => {
      const data = req.postDataJSON()
      if (data.message.includes('XSS')) {
        return route.fulfill({
          json: {
            reply: '<script>window.__cinemaXss=1</script><img src=x onerror="window.__cinemaXss=2"> **An toàn**',
            links: [],
            suggestions: [],
          },
        })
      }
      return route.fulfill({
        json: {
          reply: '- **Phim hôm nay**: vé Thường 80.000 đ, VIP 100.000 đ.',
          links: [
            { label: 'Xem lịch chiếu', to: '/showtimes' },
            { label: 'Danh sách phim', to: '/#films' },
            { label: 'Đường dẫn 404 bị chặn', to: '/movies' },
            { label: 'Link ngoài bị chặn', to: 'https://evil.example.test' },
          ],
          suggestions: ['Giá bắp nước'],
        },
      })
    },
  })
  try {
    await page.goto(base + '/info/about')
    await page.getByRole('button', { name: 'Mở trợ lý Cinema' }).click()
    await page.getByRole('dialog', { name: 'Trợ lý Cinema' }).waitFor()

    // Click quick suggestion chip
    await page.getByRole('button', { name: 'Phim đang chiếu hôm nay có gì?' }).click()
    await page.locator('.cinema-chat-bubble--assistant', { hasText: '80.000 đ' }).waitFor()

    // Verify CSRF header sent on POST /api/chat
    const postCall = calls.find(c => c.path === '/api/chat' && c.method === 'POST')
    assert.ok(postCall)
    assert.equal(postCall.headers['x-xsrf-token'], 'chat-csrf-token')

    // Only safe internal links rendered; external evil link and non-existent /movies filtered out
    assert.equal(await page.locator('.cinema-chat-link').count(), 2)
    assert.equal(await page.locator('.cinema-chat-link').nth(0).getAttribute('href'), '/showtimes')
    assert.equal(await page.locator('.cinema-chat-link').nth(1).getAttribute('href'), '/#films')
    // Single site <header> landmark preserved and chat action icons stay full size
    assert.equal(await page.locator('header').count(), 1)
    const iconWidths = await page.evaluate(() => Array.from(document.querySelectorAll('.cinema-chat-icon-btn svg, .cinema-chat-send svg')).map(el => el.getBoundingClientRect().width))
    assert.equal(iconWidths.length, 3)
    for (const width of iconWidths) {
      assert.ok(width >= 15, `Chat button icon squished: ${width}`)
    }
    await shot(page, 'chat-desktop-open')

    // XSS payload must render as harmless text and never execute
    await page.locator('#cinema-chat-input').fill('Test XSS payload')
    await page.getByRole('button', { name: 'Gửi câu hỏi' }).click()
    await page.locator('.cinema-chat-bubble--assistant', { hasText: 'An toàn' }).waitFor()
    assert.equal(await page.evaluate(() => window.__cinemaXss), undefined)

    // Session history persists across reload in same tab
    await page.reload()
    await page.getByRole('button', { name: 'Mở trợ lý Cinema' }).click()
    await page.locator('.cinema-chat-bubble--assistant', { hasText: '80.000 đ' }).waitFor()

    // Reset clears history and restores initial chips
    await page.getByRole('button', { name: 'Cuộc trò chuyện mới' }).click()
    assert.equal(await page.locator('.cinema-chat-bubble--user').count(), 0)
    assert.equal(await page.getByRole('button', { name: 'Phim đang chiếu hôm nay có gì?' }).count(), 1)

    // Safe internal navigation works
    await page.getByRole('button', { name: 'Phim đang chiếu hôm nay có gì?' }).click()
    await page.locator('.cinema-chat-link', { hasText: 'Xem lịch chiếu' }).click()
    await page.waitForURL('**/showtimes')
  } finally {
    await context.close()
  }
})

test('mobile viewport renders cleanly without horizontal overflow', async () => {
  const { context, page } = await fixture({ enabled: true, mobile: true })
  try {
    await page.goto(base + '/info/about')
    await page.getByRole('button', { name: 'Mở trợ lý Cinema' }).click()
    await page.getByRole('dialog', { name: 'Trợ lý Cinema' }).waitFor()
    await page.getByRole('button', { name: 'Phim đang chiếu hôm nay có gì?' }).click()
    await page.locator('.cinema-chat-bubble--assistant', { hasText: '80.000 đ' }).waitFor()
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    assert.ok(overflow <= 1, `Unexpected mobile overflow: ${overflow}`)
    await shot(page, 'chat-mobile-open')
  } finally {
    await context.close()
  }
})

test('renders cleanly on homepage inside .cinema-home without disturbing single header landmark', async () => {
  const { context, page } = await fixture({ enabled: true, mobile: false })
  try {
    await page.goto(base + '/')
    await page.getByRole('button', { name: 'Mở trợ lý Cinema' }).click()
    await page.getByRole('dialog', { name: 'Trợ lý Cinema' }).waitFor()
    assert.equal(await page.locator('header').count(), 1)
    const panelBox = await page.locator('.cinema-chat-panel').boundingBox()
    const headerBox = await page.locator('.cinema-chat-header').boundingBox()
    assert.ok(panelBox && headerBox)
    assert.ok(headerBox.y >= panelBox.y - 1 && headerBox.y <= panelBox.y + 4, 'Chat header should stay anchored inside panel')
    assert.ok(headerBox.height < 90, `Unexpected chat header height on homepage: ${headerBox.height}`)
    await shot(page, 'chat-home-open')
  } finally {
    await context.close()
  }
})

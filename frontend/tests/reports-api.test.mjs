import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { testEnvironment } from './testEnvironment.mjs'
const base = 'http://127.0.0.1:4282'
let browser, server
before(async () => {
  server = spawn(process.execPath, ['--preserve-symlinks', 'scripts/vite.mjs', 'dev', '--host', '127.0.0.1', '--port', '4282', '--strictPort'], { stdio: 'ignore', env: { ...process.env, ...testEnvironment, VITE_CINEMA_AUTH_SOURCE: 'api', VITE_CINEMA_ADMIN_MOVIE_SOURCE: 'api', VITE_API_BASE_URL: base, CINEMA_VITE_CACHE_DIR: 'node_modules/.tmp/reports-api-4282' } })
  for (let n = 0; n < 150; n++) { try { if ((await fetch(base)).ok) break } catch { /* starting */ } await delay(100) }
  browser = await chromium.launch({ headless: true })
})
after(async () => { await browser?.close(); server?.kill() })
const show = { id: '9007199254740993', movieId: '52', roomId: '7', startAt: '2026-11-09T11:00:00Z', endAt: '2026-11-09T12:30:00Z', movie: 'Phim thực từ API', room: 'Phòng 07', state: 'RUNNING', status: 'OPEN', sold: 0, capacity: null, occupancy: null }
const shows = { items: [show], total: 24, summary: { shows: 24, cancelledShows: 1, missingCapacity: 23, knownCapacity: 0, knownSold: 0, occupancy: null } }
const operations = { collected: 310000, confirmedOrders: 1, issuedTickets: 3, issuedPlaces: 4, unknownPayments: 2, pendingRefunds: 1, processingRefunds: 0, unknownRefunds: 1, failedRefunds: 1, outstandingAmount: 900000 }
const ticketActivity = {
  rows: [
    { period: '2026-11-08', confirmedOrders: 1, issuedTickets: 1, issuedPlaces: 1, cancelledOrders: 0, voidedTickets: 0, voidedPlaces: 0 },
    { period: '2026-11-09', confirmedOrders: 1, issuedTickets: 3, issuedPlaces: 4, cancelledOrders: 1, voidedTickets: 3, voidedPlaces: 4 },
  ],
  totals: { confirmedOrders: 2, issuedTickets: 4, issuedPlaces: 5, cancelledOrders: 1, voidedTickets: 3, voidedPlaces: 4 },
}
const cash = { rows: [{ period: '2026-11-09', collected: 310000, refunded: 620000, net: -310000, receipts: 1 }], totals: { collected: 310000, refunded: 620000, net: -310000, ticketSales: 180000, foodSales: 130000, otherReceipts: 0, orderRefunds: 310000, otherRefunds: 310000 } }
const report = { asOf: '2026-11-09T12:00:00Z', cash, operations, shows, ticketActivity, automaticProcessingEnabled: false, movies: { items: [{ id: '52', name: 'Tên phim snapshot', tickets: 1, places: 2, ticketAmount: 180000, voidTickets: 1, orders: 1 }], total: 1, totals: { tickets: 1, places: 2, ticketAmount: 180000, voidTickets: 1 } }, foods: { items: [{ id: '8', name: 'Combo snapshot', quantity: 3, amount: 130000, cancelledAmount: 130000 }], total: 1, totals: { quantity: 3, amount: 130000, cancelledAmount: 130000 } } }
async function setup() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce', acceptDownloads: true }), page = await context.newPage(), calls = []
  let failed = false, oldResponse = false
  await context.route(base + '/api/**', async route => {
    const url = new URL(route.request().url()), p = url.pathname; calls.push({ path: p, query: Object.fromEntries(url.searchParams) })
    if (p === '/api/auth/csrf') return route.fulfill({ json: { token: 'fixture', headerName: 'X-XSRF-TOKEN' } })
    if (p === '/api/auth/refresh') return route.fulfill({ json: { accessToken: 'fixture', expiresAt: new Date(Date.now() + 900000).toISOString(), sessionFamily: 'fixture', user: { accountId: '2', fullName: 'Admin test', role: 'ADMIN' } } })
    if (p === '/api/notifications/summary') return route.fulfill({ json: { unread: 0, throughId: '0' } })
    if (p.startsWith('/api/admin/reports') && failed) return route.fulfill({ status: 503, json: {} })
    if (p.endsWith('/overview')) return route.fulfill({ json: { today: '2026-11-09', asOf: report.asOf, week: cash, operations, shows,
      ticketActivity: { rows: [ticketActivity.rows[1]], totals: ticketActivity.rows[1] },
      bookings: [], reviews: [{ id: '41', customer: 'Khách API', movie: 'Phim API', rating: 4, excerpt: '<script>không thực thi</script>', status: 'HIDDEN', createdAt: report.asOf }], automaticProcessingEnabled: false } })
    if (p.endsWith('/options')) return route.fulfill({ json: { movies: [{ id: '52', name: 'Phim thực từ API' }], rooms: [{ id: '7', name: 'Phòng 07' }] } })
    if (p.endsWith('/entries')) return route.fulfill({ json: { items: [{ id: '91', amount: 100000, status: url.searchParams.get('status') || 'SUCCEEDED', createdAt: report.asOf, succeededAt: report.asOf }], total: 1 } })
    if (p.endsWith('/export')) return route.fulfill({ contentType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', body: Buffer.from('PK fixture download; real XLSX is checked in SQL tests') })
    if (p === '/api/admin/reports') { const data = structuredClone(report); if (oldResponse) { const old = url.searchParams.get('from') === '2026-11-01'; data.cash.totals.collected = old ? 111000 : 222000; if (old) await delay(700) } return route.fulfill({ json: data }) }
    return route.fulfill({ status: 404, json: {} })
  })
  page.setDefaultTimeout(15000)
  return { context, page, calls, fail: v => { failed = v }, delayOld: () => { oldResponse = true } }
}
test('overview has four operational metrics, no demo rail, current-state links and safe review preview', async () => {
  const s = await setup()
  try {
    await s.page.goto(base + '/admin'); await s.page.getByRole('heading', { name: 'Lịch chiếu hôm nay', exact: true }).waitFor()
    assert.equal(await s.page.locator('.metric').count(), 4); assert.equal(await s.page.locator('.activity-rail').count(), 0)
    await s.page.getByText('Đơn hủy hôm nay: 1', { exact: true }).waitFor()
    await s.page.getByText('Vé vô hiệu do hủy hôm nay: 3 vé · 4 chỗ', { exact: true }).waitFor()
    await s.page.getByRole('cell', { name: '0 / Chưa đủ dữ liệu', exact: true }).waitFor()
    assert.equal(await s.page.locator('.report-reviews script').count(), 0)
    await s.page.getByText('Chưa có sức chứa ghi nhận để tính tỷ lệ.', { exact: true }).waitFor()
    await s.page.getByRole('link', { name: /Thanh toán cần đối soát/ }).click(); await s.page.locator('.sheet[open]').waitFor()
    assert.ok(s.calls.some(r => r.path.endsWith('/entries') && r.query.status === 'UNKNOWN' && r.query.type === 'payments'))
    await s.page.keyboard.press('Escape'); await s.page.setViewportSize({ width: 390, height: 844 }); await s.page.waitForTimeout(300)
    assert.equal(await s.page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
  } finally { await s.context.close() }
})
test('report filters apply once, persist in URL, support distinct views and export the applied tab', async () => {
  const s = await setup()
  try {
    await s.page.goto(base + '/admin/reports?from=2026-11-01&to=2026-11-09&tab=cash'); await s.page.locator('.metric').first().waitFor(); const count = s.calls.filter(r => r.path === '/api/admin/reports').length
    await s.page.getByLabel('Từ ngày', { exact: true }).fill('2026-11-02'); await s.page.waitForTimeout(100); assert.equal(s.calls.filter(r => r.path === '/api/admin/reports').length, count)
    await s.page.getByRole('button', { name: 'Áp dụng', exact: true }).click(); await s.page.waitForURL(/from=2026-11-02/)
    await s.page.getByRole('tab', { name: 'Phim & suất chiếu', exact: true }).click()
    const activity = s.page.locator('section').filter({ has: s.page.getByRole('heading', { name: 'Hoạt động đơn và vé theo kỳ' }) }).last()
    await activity.getByRole('cell', { name: '2026-11-09', exact: true }).waitFor()
    assert.deepEqual(await activity.locator('tbody tr').last().locator('td').allTextContents(), ['2026-11-09', '1', '3', '4', '1', '3', '4'])
    await s.page.getByRole('button', { name: 'Vận hành · theo ngày chiếu', exact: true }).click()
    await s.page.getByText('Suất hủy theo ngày bắt đầu:', { exact: false }).waitFor()
    await activity.getByRole('cell', { name: '2026-11-08', exact: true }).waitFor()
    await s.page.getByLabel('Phim báo cáo').selectOption('52')
    await s.page.getByLabel('Phòng báo cáo').selectOption('7')
    await s.page.getByRole('button', { name: 'Áp dụng', exact: true }).click()
    await s.page.waitForURL(/movie=52.*room=7/)
    await activity.getByRole('cell', { name: '2026-11-09', exact: true }).waitFor()
    const movieDownload = s.page.waitForEvent('download')
    await s.page.getByRole('button', { name: 'Xuất Excel', exact: true }).click()
    assert.match((await movieDownload).suggestedFilename(), /cinema-movies-.*\.xlsx$/)
    assert.ok(s.calls.some(r => r.path.endsWith('/export') && r.query.tab === 'movies' && r.query.view === 'shows' && r.query.movie === '52' && r.query.room === '7'))
    await s.page.getByRole('tab', { name: 'Bắp & nước', exact: true }).click(); await s.page.getByRole('heading', { name: 'Bắp & nước theo đơn xác nhận', exact: true }).waitFor()
    const download = s.page.waitForEvent('download'); await s.page.getByRole('button', { name: 'Xuất Excel', exact: true }).click(); assert.match((await download).suggestedFilename(), /\.xlsx$/)
    assert.ok(s.calls.some(r => r.path.endsWith('/export') && r.query.tab === 'foods' && r.query.from === '2026-11-02'))
    await s.page.getByLabel('Từ ngày', { exact: true }).fill('2020-01-01'); await s.page.getByRole('button', { name: 'Áp dụng', exact: true }).click(); await s.page.getByText('Chọn khoảng ngày hợp lệ, tối đa 366 ngày.', { exact: true }).waitFor()
  } finally { await s.context.close() }
})
test('late responses cannot replace a newer applied range and API failures have retry without demo fallback', async () => {
  const s = await setup()
  try {
    s.delayOld(); await s.page.goto(base + '/admin/reports?from=2026-11-01&to=2026-11-09&tab=cash'); await s.page.getByLabel('Từ ngày', { exact: true }).fill('2026-11-02'); await s.page.getByRole('button', { name: 'Áp dụng', exact: true }).click()
    await s.page.locator('.metric').filter({ hasText: 'Tổng thu' }).getByText('222.000 ₫', { exact: true }).waitFor(); await s.page.waitForTimeout(800); assert.equal(await s.page.getByText('111.000 ₫', { exact: true }).count(), 0)
    s.fail(true); await s.page.getByRole('button', { name: 'Tải lại dữ liệu trang', exact: true }).click(); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor(); assert.equal(await s.page.getByText('Doanh thu đơn xác nhận', { exact: true }).count(), 0)
    s.fail(false); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).click(); await s.page.locator('.metric').first().waitFor()
  } finally { await s.context.close() }
})

test('malformed successful API responses show retry and keep the Admin shell usable', async () => {
  const s = await setup(), errors = []
  s.page.on('pageerror', e => errors.push(e.message))
  try {
    await s.context.route('**/api/admin/reports/overview*', route => route.fulfill({ contentType: 'text/html', body: '<html>unavailable upstream</html>' }))
    await s.page.goto(base + '/admin'); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor()
    assert.equal(await s.page.locator('.cinema-admin').count(), 1)
    await s.context.route('**/api/admin/reports?*', route => route.fulfill({ json: {} }))
    await s.page.goto(base + '/admin/reports?tab=cash'); await s.page.getByRole('button', { name: 'Thử lại', exact: true }).waitFor()
    assert.deepEqual(errors, [])
  } finally { await s.context.close() }
})

test('all API admin pages show one icon-only refresh at the right edge and keep their route when refreshed', async () => {
  const s = await setup(), errors = [], requests = []
  const routes = [
    ['', '/api/admin/reports/overview'], ['reports', '/api/admin/reports'],
    ['movies', '/api/admin/movies'], ['showtimes', '/api/admin/showtimes'],
    ['rooms', '/api/admin/rooms'], ['foods', '/api/admin/foods'],
    ['bookings', '/api/admin/transactions/bookings'], ['tickets', '/api/admin/transactions/tickets'],
    ['payments', '/api/admin/transactions/payments'], ['refunds', '/api/admin/refunds'],
    ['accounts', '/api/admin/accounts'], ['news', '/api/admin/news'],
    ['reviews', '/api/admin/reviews'], ['notifications', '/api/notifications'],
    ['audit', '/api/admin/audit'],
  ]
  const emptyPage = { items: [], rows: [], total: 0, page: 0, size: 20, unread: 0, throughId: '0' }
  const arrays = new Set(['/api/admin/showtimes', '/api/admin/rooms', '/api/admin/foods', '/api/admin/refunds', '/api/admin/genres'])
  s.page.on('pageerror', error => errors.push(error.message))
  await s.context.route(base + '/api/**', route => {
    const path = new URL(route.request().url()).pathname
    requests.push(path)
    if (path.startsWith('/api/admin/reports') || path.startsWith('/api/auth/') || path.endsWith('/summary')) return route.fallback()
    return route.fulfill({ json: arrays.has(path) ? [] : emptyPage })
  })
  try {
    for (const [route, endpoint] of routes) {
      await s.page.setViewportSize({ width: 1440, height: 900 })
      await s.page.goto(base + '/admin' + (route ? '/' + route : ''))
      const title = s.page.locator('main .page-title').first()
      const refresh = title.getByRole('button', { name: 'Tải lại dữ liệu trang', exact: true })
      await refresh.waitFor().catch(error => {
        throw new Error(`Không thấy nút làm mới ở /admin/${route}. ${errors.join(' ')}`, { cause: error })
      })
      assert.equal(await s.page.getByRole('button', { name: 'Tải lại dữ liệu trang', exact: true }).count(), 1, route)
      assert.equal(await refresh.innerText(), '', route)
      assert.equal(await s.page.getByText(/Dữ liệu API|Các màn khác demo|Thông tin dữ liệu/).count(), 0, route)
      assert.equal(await s.page.getByText(/^(Tải lại|Làm mới)( dữ liệu trang)?$/).count(), 0, route)
      assert.equal(await s.page.locator('.app-footer').innerText(), '© 2026 Cinema')
      for (const width of [1440, 390]) {
        await s.page.setViewportSize({ width, height: 900 })
        const [header, icon] = await Promise.all([title.boundingBox(), refresh.boundingBox()])
        assert.ok(Math.abs(header.x + header.width - icon.x - icon.width) <= 1, route + ' @ ' + width)
        assert.ok(Math.abs(header.y - icon.y) <= 1, route + ' @ ' + width)
      }
      const url = s.page.url()
      const requested = s.page.waitForRequest(req => new URL(req.url()).pathname === endpoint)
      await refresh.click()
      await requested
      assert.equal(s.page.url(), url, route)
      assert.ok(requests.filter(path => path === endpoint).length >= 2, route)
      const output = process.env.CINEMA_ADMIN_UI_QA_DIR
      if (output && ['tickets', 'reports', 'notifications', 'showtimes', 'reviews', 'news'].includes(route)) {
        await mkdir(output, { recursive: true })
        const sample = route === 'reviews' ? s.page.locator('.admin-reviews') : title
        await sample.screenshot({ path: join(output, route + '-mobile.png') })
        await s.page.setViewportSize({ width: 1440, height: 900 })
        await sample.screenshot({ path: join(output, route + '-desktop.png') })
      }
    }
    assert.deepEqual(errors, [])
  } finally { await s.context.close() }
})

test('report charts render actual series, update with theme and remain contained on mobile', async () => {
  const s = await setup(), errors = []
  const output = process.env.CINEMA_REPORT_CHARTS_QA_DIR
  const capture = async (name, locator) => {
    if (!output) return
    await mkdir(output, { recursive: true })
    const path = join(output, name + '.png')
    if (locator) await locator.screenshot({ path })
    else await s.page.screenshot({ path, fullPage: true })
  }
  const plotted = async name => {
    const chart = s.page.getByRole('img', { name, exact: true })
    await chart.waitFor()
    await s.page.waitForFunction(label => {
      const canvas = [...document.querySelectorAll('canvas')].find(el => el.getAttribute('aria-label') === label)
      if (!canvas?.width || !canvas.height) return false
      const pixels = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data
      return pixels.some((channel, index) => index % 4 === 3 && channel > 0)
    }, name)
  }
  s.page.on('pageerror', e => errors.push(e.message))

  const rows = [410000, 290000, 850000, 720000, 1280000, 970000, 680000].map((collected, index) => {
    const refunded = index === 4 ? 1420000 : index * 120000
    return {
      period: '2026-11-0' + (index + 3), collected, refunded, net: collected - refunded, receipts: index + 1,
      ticketSales: collected * 0.65, foodSales: collected * 0.25, otherReceipts: collected * 0.1,
      orderRefunds: refunded * 0.8, otherRefunds: refunded * 0.2,
    }
  })
  const totalsFor = (items, keys) => Object.fromEntries(keys.map(key => [
    key, items.reduce((sum, row) => sum + row[key], 0),
  ]))
  const week = { rows, totals: totalsFor(rows, Object.keys(rows[0]).filter(key => key !== 'period')) }
  const showWithCapacity = { ...show, id: '90', sold: 38, capacity: 72, occupancy: 52.78 }
  const chartShows = {
    items: [showWithCapacity, show], total: 2,
    summary: { shows: 3, cancelledShows: 1, missingCapacity: 1, knownCapacity: 72, knownSold: 38, occupancy: 52.78 },
  }
  const movies = ['Cuộc đua ngoài không gian', 'Thành phố dưới mưa', 'Ngày mới', 'Tháng mười một'].map((name, i) => ({
    id: String(i + 5), name, nameVariants: 1, legacyNames: 0,
    orders: 25 - i * 5, tickets: 42 - i * 9, places: 49 - i * 11, ticketAmount: 3640000 - i * 890000, voidTickets: i,
  }))
  const foods = ['Combo đôi', 'Bắp caramel', 'Trà đào', 'Bắp phô mai'].map((name, i) => ({
    id: String(i + 15), name, nameVariants: 1, quantity: 30 - i * 6, amount: 2200000 - i * 610000,
    cancelledQuantity: i + 1, cancelledAmount: 40000 * (i + 1),
  }))
  const chartReport = {
    ...report, cash: week, shows: chartShows, automaticProcessingEnabled: true,
    movies: { items: movies, total: movies.length, totals: totalsFor(movies, ['tickets', 'places', 'ticketAmount', 'voidTickets']) },
    foods: { items: foods, total: foods.length, totals: totalsFor(foods, ['quantity', 'amount', 'cancelledAmount']) },
  }
  await s.context.route('**/api/admin/reports/overview?*', route => route.fulfill({ json: {
    today: '2026-11-09', asOf: report.asOf, week, shows: chartShows, bookings: [], reviews: [],
    operations: { ...operations, collected: rows.at(-1).collected },
    automaticProcessingEnabled: true,
  } }))
  await s.context.route('**/api/admin/reports?*', route => route.fulfill({ json: chartReport }))

  try {
    await s.page.goto(base + '/admin')
    await plotted('Tổng thu và hoàn thành công theo kỳ, đơn vị đồng')
    await plotted('Các nguồn thu theo kỳ, đơn vị đồng')
    await plotted('Tỷ trọng chỗ bán hợp lệ trên các suất có sức chứa ghi nhận')
    assert.equal(await s.page.locator('.report-attention-chart meter').count(), 5)
    await capture('overview-light')
    await capture('overview-trend', s.page.locator('.report-feature-grid'))
    await capture('overview-composition', s.page.locator('.report-visual-grid').first())
    if (output) {
      const plot = s.page.locator('.report-plot-trend canvas')
      await plot.hover({ position: { x: Math.floor((await plot.boundingBox()).width / 2), y: 110 } })
      await capture('overview-trend-hover', s.page.locator('.report-feature-grid'))
    }

    const net = s.page.getByRole('button', { name: 'Thu ròng', exact: true })
    await net.focus()
    await net.press('Enter')
    await plotted('Thu ròng theo kỳ, đơn vị đồng')
    const trend = s.page.getByRole('img', { name: 'Thu ròng theo kỳ, đơn vị đồng', exact: true })
    const light = await trend.evaluate(canvas => canvas.toDataURL())
    await s.page.getByRole('button', { name: 'Chuyển giao diện tối' }).click()
    await s.page.waitForFunction(previous => document.querySelector('.report-plot-trend canvas').toDataURL() !== previous, light)
    await capture('overview-dark')
    await s.page.getByRole('button', { name: 'Chuyển giao diện sáng' }).click()

    await s.page.getByRole('link', { name: 'Xem báo cáo →', exact: true }).click()
    await plotted('Tỷ trọng các nguồn thu')
    await plotted('Tỷ trọng các khoản hoàn')
    await s.page.getByText('-140.000 ₫', { exact: true }).waitFor()
    await capture('reports-cash')

    await s.page.getByRole('tab', { name: 'Phim & suất chiếu' }).click()
    await plotted('Vé thương mại đã phát hành theo phim')
    assert.equal(await s.page.locator('.report-ranked-bars li').count(), 4)
    await capture('reports-movies')
    await s.page.getByRole('button', { name: 'Vận hành · theo ngày chiếu' }).click()
    await s.page.locator('.report-ranked-bars').getByText('52,78%', { exact: true }).waitFor()
    assert.equal(await s.page.locator('.report-ranked-bars li').count(), 1)
    await capture('reports-shows')

    await s.page.getByRole('tab', { name: 'Bắp & nước' }).click()
    await plotted('Số lượng món bán và số lượng thuộc đơn hiện hủy')
    await capture('reports-foods')
    await s.page.setViewportSize({ width: 390, height: 844 })
    await s.page.waitForFunction(() => document.querySelector('.report-plot canvas').getBoundingClientRect().width < 390)
    assert.equal(await s.page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1), false)
    await capture('reports-mobile')
    assert.deepEqual(errors, [])
  } finally { await s.context.close() }
})

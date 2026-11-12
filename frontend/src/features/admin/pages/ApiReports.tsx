import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../../shared/api/client'
import { calendarDay, vietnamToday, isCalendarDate } from '../../movies/cinemaSchedule'
import { RefreshButton } from '../components/AdminUi.jsx'
import { Attention, EntriesDrawer, Kpi, Pager, Records, ReportCard, TicketActivityCard } from './ReportUi'
import { count, getReport, money, query, showLink, state, time, type Filters, type Row } from './reporting'
import { CapacityShare, CashShare, CashSources, CashTrend, RankedBars, SalesColumns } from './ReportCharts'
import './reporting.css'
function periodLink(period: string, from: string, to: string, type: string) {
  const start = period.length === 7 ? period + '-01' : period
  const end = period.length === 7 ? new Date(Date.UTC(Number(period.slice(0, 4)), Number(period.slice(5)), 0)).toISOString().slice(0, 10) : period
  return '/admin/reports?' + new URLSearchParams({ from: start < from ? from : start, to: end > to ? to : end, tab: 'cash', entries: type })
}
export default function ApiReports({ theme }: { theme: 'light' | 'dark' }) {
  const [params, setParams] = useSearchParams(), today = vietnamToday(), tab = ['cash', 'movies', 'foods'].includes(params.get('tab') || '') ? params.get('tab') || 'cash' : 'cash', view = params.get('view') === 'shows' ? 'shows' : 'sales'
  const applied: Filters = { from: params.get('from') || calendarDay(today, -6), to: params.get('to') || today, grain: params.get('grain') || 'day', movie: params.get('movie') || '', room: params.get('room') || '', page: Number(params.get('page') || 0), size: 20 }
  const signature = [applied.from, applied.to, applied.grain, applied.movie, applied.room].join('|')
  const [draft, setDraft] = useState({ key: signature, values: applied }), [error, setError] = useState(''), [exporting, setExporting] = useState(false)
  if (draft.key !== signature) setDraft({ key: signature, values: applied })
  const q = useQuery({ queryKey: ['admin-reports', applied], retry: false, queryFn: ({ signal }) => getReport(applied, signal) })
  const options = useQuery({ queryKey: ['report-options'], queryFn: async ({ signal }) => (await apiClient.get<{ movies: Row[]; rooms: Row[] }>('/api/admin/reports/options', { signal })).data })
  const field = (key: string, value: string) => setDraft(d => ({ ...d, values: { ...d.values, [key]: value } }))
  function navigate(values: Record<string, string>) { setParams(previous => { const p = new URLSearchParams(previous); for (const [key, value] of Object.entries(values)) { if (value) p.set(key, value); else p.delete(key) } return p }) }
  function apply() { const f = draft.values; if (!isCalendarDate(f.from) || !isCalendarDate(f.to) || f.to < f.from || Date.parse(f.to + 'T00:00:00Z') - Date.parse(f.from + 'T00:00:00Z') > 365 * 86400000) { setError('Chọn khoảng ngày hợp lệ, tối đa 366 ngày.'); return } setError(''); navigate({ from: f.from, to: f.to, grain: f.grain, movie: f.movie, room: f.room, page: '0' }) }
  async function exportExcel() { if (exporting) return; setExporting(true); setError(''); try { const r = await apiClient.get('/api/admin/reports/export', { params: { ...query(applied), tab, view }, responseType: 'blob' }); const url = URL.createObjectURL(r.data); const a = document.createElement('a'); a.href = url; a.download = 'cinema-' + tab + '-' + applied.from + '-' + applied.to + '.xlsx'; a.click(); setTimeout(() => URL.revokeObjectURL(url), 1000) } catch (e) { const response = (e as { response?: { data?: Blob } }).response?.data; let message = 'Không xuất được Excel. Thử lại hoặc thu hẹp khoảng lọc.'; try { if (response instanceof Blob) message = JSON.parse(await response.text()).message || message } catch { /* Generic error remains. */ } setError(message) } finally { setExporting(false) } }
  const d = q.data
  return <section className="api-report"><div className="page-title"><div><h1>Báo cáo & thống kê</h1><p>Thu và hoàn tiền, kết quả bán vé và vận hành suất chiếu.</p></div><div className="page-title-tools"><button className="button" disabled={exporting || !d || q.isFetching} onClick={() => void exportExcel()}>{exporting ? 'Đang xuất…' : 'Xuất Excel'}</button><RefreshButton busy={q.isFetching || (tab !== 'cash' && options.isFetching)} onRefresh={() => { void q.refetch(); if (tab !== 'cash') void options.refetch() }} /></div></div><div className="report-tabs" role="tablist" aria-label="Nhóm báo cáo">{[['cash', 'Thu & hoàn tiền'], ['movies', 'Phim & suất chiếu'], ['foods', 'Bắp & nước']].map(([v, title]) => <button key={v} role="tab" aria-selected={tab === v} className="button" onClick={() => navigate({ tab: v, page: '0' })}>{title}</button>)}</div><form className="report-filters" onSubmit={e => { e.preventDefault(); apply() }}><label>Kỳ nhanh<select aria-label="Kỳ nhanh" value={draft.values.to !== today ? "custom" : draft.values.from === calendarDay(today, -6) ? "week" : draft.values.from === today ? "today" : draft.values.from === today.slice(0, 8) + "01" ? "month" : "custom"} onChange={e => { const n = e.target.value; if (n !== 'custom') setDraft(v => ({ ...v, values: { ...v.values, from: n === 'today' ? today : n === 'month' ? today.slice(0, 8) + '01' : calendarDay(today, -6), to: today } })) }}><option value="today">Hôm nay</option><option value="week">7 ngày gần nhất</option><option value="month">Tháng này</option><option value="custom">Tùy chọn</option></select></label><label>Từ ngày<input type="date" value={draft.values.from} onChange={e => field('from', e.target.value)} /></label><label>Đến ngày<input type="date" value={draft.values.to} onChange={e => field('to', e.target.value)} /></label><label>Tổng hợp<select aria-label="Tổng hợp" value={draft.values.grain} onChange={e => field('grain', e.target.value)}><option value="day">Theo ngày</option><option value="month">Theo tháng</option></select></label>{tab !== 'cash' && <><label>Phim<select aria-label="Phim báo cáo" value={draft.values.movie} onChange={e => field('movie', e.target.value)}><option value="">Tất cả phim</option>{options.data?.movies.map(r => <option key={r.id} value={String(r.id)}>{r.name}</option>)}</select></label><label>Phòng<select aria-label="Phòng báo cáo" value={draft.values.room} onChange={e => field('room', e.target.value)}><option value="">Tất cả phòng</option>{options.data?.rooms.map(r => <option key={r.id} value={String(r.id)}>{r.name}</option>)}</select></label>{options.isError && <span role="status">Chưa tải được danh sách phim và phòng.</span>}</>}<button className="button primary" type="submit">Áp dụng</button></form><p className="report-note">{applied.from} – {applied.to} · Giờ Việt Nam · Cập nhật {time(d?.asOf)}. Bộ lọc phim/phòng chỉ áp dụng bán vé, món và vận hành; dòng tiền là toàn rạp.</p>{error && <p role="alert">{error}</p>}{q.isPending ? <p role="status">Đang tải báo cáo…</p> : q.isError ? <p role="alert">Không tải được báo cáo. Kiểm tra bộ lọc và thử lại. <button onClick={() => void q.refetch()}>Thử lại</button></p> : d && <>{tab === 'cash' ? <><div className="metrics-grid report-cash-metrics"><Kpi title="Tổng thu" value={money(d.cash.totals.collected)} note="Tất cả khoản thu đã xác nhận, gồm thu muộn/dư" /><Kpi title="Hoàn thành công" value={money(d.cash.totals.refunded)} note="Tính theo ngày xác nhận hoàn" tone="lavender" /><Kpi title="Thu ròng" value={money(d.cash.totals.net)} note="Thu − hoàn trong kỳ · có thể âm · không phải lợi nhuận" /></div><div className="report-feature-grid">
      <ReportCard title="Dòng tiền theo kỳ" subtitle="VND · Thu và hoàn ghi nhận vào ngày riêng">
        <CashTrend cash={d.cash} theme={theme} />
      </ReportCard>
      <ReportCard title="Cơ cấu khoản thu" subtitle="Tỷ trọng trên tổng thu trong kỳ">
        <CashShare cash={d.cash} theme={theme} />
      </ReportCard>
    </div>
    <div className="report-two-grid report-visual-grid">
      <ReportCard title="Nguồn thu theo kỳ" subtitle="Vé và món thuộc giao dịch xác nhận đơn. Khoản khác gồm thu muộn, thu dư hoặc thu chưa gắn hợp lệ.">
        <CashSources cash={d.cash} theme={theme} />
      </ReportCard>
      <ReportCard title="Cơ cấu khoản hoàn" subtitle="Tỷ trọng trên các khoản hoàn đã xác nhận thành công">
        <CashShare cash={d.cash} theme={theme} kind="refunds" />
      </ReportCard>
    </div>
    <ReportCard title="Thu & hoàn theo kỳ" subtitle="Chi tiết giao dịch theo ngày ghi nhận"><Records rows={d.cash.rows} columns={[["period", "Kỳ", r => <Link className="text-link" to={periodLink(String(r.period), applied.from, applied.to, 'payments')}>{r.period} · xem thu</Link>], ["collected", "Tổng thu", r => money(r.collected)], ["refunded", "Hoàn thành công", r => <Link className="text-link" to={periodLink(String(r.period), applied.from, applied.to, 'refunds')}>{money(r.refunded)} · xem hoàn</Link>], ["net", "Thu ròng", r => money(r.net)], ["receipts", "Giao dịch thu", r => count(r.receipts)]]} /></ReportCard><Attention operations={d.operations} enabled={d.automaticProcessingEnabled} /></> : tab === 'movies' ? <><div className="report-toggle"><button className="button" aria-pressed={view === 'sales'} onClick={() => navigate({ view: 'sales', page: '0' })}>Bán vé · theo xác nhận đơn</button><button className="button" aria-pressed={view === 'shows'} onClick={() => navigate({ view: 'shows', page: '0' })}>Vận hành · theo ngày chiếu</button></div><TicketActivityCard activity={d.ticketActivity} />{view === 'sales' ? <>
    <div className="report-two-grid report-visual-grid">
      <ReportCard title="Tiền vé gốc theo phim" subtitle="Tối đa 6 phim trên trang hiện tại">
        <RankedBars rows={d.movies.items} valueKey="ticketAmount" format={money} />
      </ReportCard>
      <ReportCard title="Vé thương mại theo phim" subtitle="Tối đa 6 phim trên trang hiện tại · vé Couple tính là 1 vé">
        <SalesColumns rows={d.movies.items} theme={theme} kind="movies" />
      </ReportCard>
    </div>
    <ReportCard title="Bán vé theo phim" subtitle="Tính theo ngày xác nhận đơn. Cột vé vô hiệu phản ánh trạng thái hiện tại của vé bán trong kỳ."><div className="report-composition"><p>Vé: {count(d.movies.totals.tickets)}</p><p>Chỗ: {count(d.movies.totals.places)}</p><p>Tiền vé gốc: {money(d.movies.totals.ticketAmount)}</p><p>Vé hiện vô hiệu: {count(d.movies.totals.voidTickets)}</p></div><Records rows={d.movies.items} columns={[["name", "Phim", r => <>{r.name}<small>{count(r.nameVariants)} tên lịch sử · {count(r.legacyNames)} đơn thiếu snapshot tên</small></>], ["orders", "Đơn xác nhận"], ["tickets", "Vé thương mại"], ["places", "Số chỗ"], ["ticketAmount", "Tiền vé gốc", r => money(r.ticketAmount)], ["voidTickets", "Vé hiện vô hiệu"], ["id", "Suất phim", r => <Link className="text-link" to={'/admin/showtimes?date=' + applied.from + '&movie=' + r.id}>Xem lịch phim →</Link>]]} /><Pager page={applied.page} size={20} total={d.movies.total} onChange={p => navigate({ page: String(p) })} /></ReportCard></> : <>
    <div className="report-two-grid report-visual-grid">
      <ReportCard title="Lấp đầy theo sức chứa ghi nhận" subtitle={'Toàn bộ tập lọc · thiếu dữ liệu: ' + count(d.shows.summary.missingCapacity) + ' suất · loại suất hủy'}>
        <CapacityShare summary={d.shows.summary} theme={theme} />
      </ReportCard>
      <ReportCard title="Lấp đầy theo suất" subtitle="Tối đa 6 suất đủ dữ liệu trên trang hiện tại · loại suất hủy">
        <RankedBars rows={d.shows.items.filter(row => row.state !== 'CANCELLED' && row.occupancy != null).map(row => ({
          ...row, label: String(row.movie) + ' · ' + String(row.room) + ' · ' + time(row.startAt),
        }))} valueKey="occupancy" nameKey="label" scale={100} format={value => count(value) + '%'} />
      </ReportCard>
    </div>
    <ReportCard title="Vận hành suất chiếu" subtitle="Số chỗ có vé còn hiệu lực theo từng suất."><div className="report-composition"><p>Lấp đầy có trọng số trên suất đủ dữ liệu: <strong>{d.shows.summary.occupancy == null ? 'Chưa đủ dữ liệu' : count(d.shows.summary.occupancy) + '%'}</strong></p><p>Chỗ hợp lệ / sức chứa đã biết: {count(d.shows.summary.knownSold)} / {count(d.shows.summary.knownCapacity)}</p><p>Suất thiếu dữ liệu sức chứa: {count(d.shows.summary.missingCapacity)}</p><p>Suất hủy theo ngày bắt đầu: <strong>{count(d.shows.summary.cancelledShows)}</strong></p></div><Records rows={d.shows.items} columns={[["startAt", "Ngày giờ", r => <Link className="text-link" to={showLink(r)}>{time(r.startAt)}</Link>], ["movie", "Phim"], ["room", "Phòng"], ["sold", "Chỗ bán hợp lệ"], ["capacity", "Sức chứa khi mở bán", r => r.capacity ?? 'Chưa đủ dữ liệu'], ["occupancy", "Lấp đầy", r => r.state === 'CANCELLED' ? 'Không tính' : r.occupancy == null ? 'Chưa đủ dữ liệu' : r.occupancy + '%'], ["state", "Trạng thái", r => state(r.state)]]} /><Pager page={applied.page} size={20} total={d.shows.total} onChange={p => navigate({ page: String(p) })} /></ReportCard></>}</> : <>
    <div className="report-two-grid report-visual-grid">
      <ReportCard title="Giá trị bán gốc theo món" subtitle="Tối đa 6 món trên trang hiện tại">
        <RankedBars rows={d.foods.items} valueKey="amount" format={money} />
      </ReportCard>
      <ReportCard title="Số lượng bán theo món" subtitle="Tối đa 6 món trên trang hiện tại · theo đơn xác nhận">
        <SalesColumns rows={d.foods.items} theme={theme} kind="foods" />
      </ReportCard>
    </div>
    <ReportCard title="Bắp & nước theo đơn xác nhận" subtitle="Tên và giá ghi nhận khi bán. Số lượng combo tính theo đơn vị combo."><div className="report-composition"><p>Số lượng: {count(d.foods.totals.quantity)}</p><p>Giá trị bán gốc: {money(d.foods.totals.amount)}</p><p>Giá trị thuộc đơn hiện đã hủy: {money(d.foods.totals.cancelledAmount)}</p></div><p className="report-warning">Tiền hoàn được ghi theo tổng đơn hàng.</p><Records rows={d.foods.items} columns={[["id", "ID món"], ["name", "Tên món khi bán", r => <>{r.name}<small>{count(r.nameVariants)} tên lịch sử; tên đại diện, không tách trùng doanh số</small></>], ["quantity", "Số lượng bán"], ["amount", "Giá trị gốc", r => money(r.amount)], ["cancelledQuantity", "SL thuộc đơn hiện hủy"], ["cancelledAmount", "Giá trị thuộc đơn hiện hủy", r => money(r.cancelledAmount)]]} /><Pager page={applied.page} size={20} total={d.foods.total} onChange={p => navigate({ page: String(p) })} /></ReportCard></>}</>}<EntriesDrawer from={applied.from} to={applied.to} /></section>
}

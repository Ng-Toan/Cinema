import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { Avatar } from '../../../shared/ui/Avatar'
import { RefreshButton } from '../components/AdminUi.jsx'
import { Attention, Kpi, Pager, Records, ReportCard } from './ReportUi'
import { code, count, getOverview, money, showLink, state, time } from './reporting'
import { CapacityShare, CashSources, CashTrend } from './ReportCharts'
import './reporting.css'
export default function ApiOverview({ theme }: { theme: 'light' | 'dark' }) {
  const [scope, setScope] = useState('active'), [page, setPage] = useState(0)
  const q = useQuery({ queryKey: ['admin-overview', scope, page], retry: false, queryFn: ({ signal }) => getOverview(scope, page, signal) })
  const d = q.data
  const activity = d?.ticketActivity?.totals
  return <section className="api-report"><div className="page-title"><div><h1>Tổng quan</h1><p>Hoạt động hôm nay và những giao dịch cần kiểm tra.</p></div><RefreshButton busy={q.isFetching} onRefresh={() => void q.refetch()} /></div>{q.isPending ? <p role="status">Đang tải tổng quan…</p> : q.isError ? <p role="alert">Không tải được tổng quan. <button onClick={() => void q.refetch()}>Thử lại</button></p> : d && <><p className="date-caption">Hôm nay: {d.today} <span>Cập nhật {time(d.asOf)}</span></p><div className="metrics-grid"><Kpi title="Tiền thu hôm nay" value={money(d.operations.collected)} note="Mọi khoản thu được xác nhận, gồm thu muộn/thu dư" /><Kpi title="Đơn xác nhận hôm nay" value={count(d.operations.confirmedOrders)} note="Xác nhận / cấp vé lần đầu"
        detail={'Đơn hủy hôm nay: ' + (activity ? count(activity.cancelledOrders) : '—')} tone="lavender" /><Kpi title="Vé phát hành hôm nay" value={count(d.operations.issuedTickets)} note={count(d.operations.issuedPlaces) + ' chỗ · Couple: 1 vé, 2 chỗ'}
        detail={'Vé vô hiệu do hủy hôm nay: ' + (activity ? count(activity.voidedTickets) + ' vé · ' + count(activity.voidedPlaces) + ' chỗ' : '—')} /><Kpi title="Suất chiếu hôm nay" value={count(Number(d.shows.summary.shows || 0) - Number(d.shows.summary.cancelledShows || 0))} note={count(d.shows.summary.cancelledShows) + ' suất hủy riêng · theo ngày bắt đầu'} tone="lavender" /></div>
      <div className="report-feature-grid">
        <ReportCard title="Dòng tiền 7 ngày gần nhất" subtitle="VND · Theo ngày ghi nhận thu và hoàn, gồm hôm nay" actions={
          <Link className="text-link" to={'/admin/reports?from=' + (d.week.rows[0]?.period ?? d.today) + '&to=' + d.today + '&tab=cash'}>Xem báo cáo →</Link>
        }><CashTrend cash={d.week} theme={theme} /></ReportCard>
        <Attention operations={d.operations} enabled={d.automaticProcessingEnabled} chart />
      </div>
      <div className="report-two-grid report-visual-grid">
        <ReportCard title="Nguồn thu 7 ngày gần nhất" subtitle="Vé và bắp nước thuộc giao dịch xác nhận đơn">
          <CashSources cash={d.week} theme={theme} />
        </ReportCard>
        <ReportCard title="Lấp đầy hôm nay" subtitle={'Suất có sức chứa ghi nhận · thiếu dữ liệu: ' + count(d.shows.summary.missingCapacity) + ' suất · loại suất hủy'}>
          <CapacityShare summary={d.shows.summary} theme={theme} />
        </ReportCard>
      </div>
      <div className="report-overview-grid"><ReportCard title="Lịch chiếu hôm nay" subtitle="Sức chứa ghi nhận khi mở bán" actions={<Link className="text-link" to={'/admin/showtimes?date=' + d.today}>Xem lịch chiếu →</Link>}><div className="report-toggle">{[['active', 'Đang / Sắp chiếu'], ['history', 'Đã kết thúc / Hủy'], ['all', 'Tất cả']].map(([v, text]) => <button key={v} className="button" aria-pressed={scope === v} onClick={() => { setScope(v); setPage(0) }}>{text}</button>)}</div><Records rows={d.shows.items} columns={[["startAt", "Giờ", r => <Link className="text-link" to={showLink(r)}>{time(r.startAt)}</Link>], ["movie", "Phim"], ["room", "Phòng"], ["sold", "Chỗ bán còn hiệu lực / Sức chứa", r => count(r.sold) + ' / ' + (r.capacity == null ? 'Chưa đủ dữ liệu' : count(r.capacity))], ["state", "Trạng thái", r => state(r.state) + (r.status === 'DRAFT' ? ' · Chưa mở bán' : '')]]} /><Pager page={page} size={10} total={d.shows.total} onChange={setPage} /></ReportCard></div><div className="report-two-grid"><ReportCard title="Đơn thanh toán gần nhất" actions={<Link className="text-link" to="/admin/bookings">Xem tất cả →</Link>}><Records rows={d.bookings} columns={[["id", "Đơn", r => <Link className="text-link" to={'/admin/bookings?id=' + r.id}>{code('DON', r.id)}</Link>], ["customer", "Khách"], ["movie", "Phim"], ["amount", "Số tiền", r => money(r.amount)], ["confirmedAt", "Xác nhận", r => time(r.confirmedAt)], ["status", "Hiện tại", r => state(r.status)]]} /></ReportCard><ReportCard title="Đánh giá mới từ khán giả" actions={<Link className="text-link" to="/admin/reviews">Xem tất cả →</Link>}><div className="report-reviews">{d.reviews.length ? d.reviews.map(r => <Link key={r.id} to={'/admin/reviews?id=' + r.id}><Avatar url={r.avatar ? String(r.avatar) : null} /><div><strong>{r.customer} · {r.rating}/5 sao</strong><span>{r.movie}</span><p>{r.excerpt}</p><small>{time(r.createdAt)} · {state(r.status)}</small></div></Link>) : <p>Chưa có đánh giá.</p>}</div></ReportCard></div></>}</section>
}

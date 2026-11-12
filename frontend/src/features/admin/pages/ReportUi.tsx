import type { ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../../shared/api/client'
import { Sheet } from '../components/AdminUi.jsx'
import { code, count, money, state, time, type Row, type TicketActivity } from './reporting'
export function ReportCard({ title, subtitle, actions, children }: { title: string; subtitle?: string; actions?: ReactNode; children: ReactNode }) { return <section className="chart-card"><header><div><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div>{actions}</header>{children}</section> }
export function Kpi({ title, value, note, detail, tone = 'blue' }: { title: string; value: string; note: string; detail?: string; tone?: string }) {
  return <div className={'metric ' + tone}>
    <span>{title}</span><div><strong>{value}</strong></div><small>{note}</small>
    {detail && <small className="report-kpi-detail">{detail}</small>}
  </div>
}
export type Column = [string, string, ((row: Row) => ReactNode)?]
export function Records({ rows, columns }: { rows: Row[]; columns: Column[] }) { return <div className="report-table-scroll"><table><thead><tr>{columns.map(([key, title]) => <th key={key}>{title}</th>)}</tr></thead><tbody>{rows.map((r, i) => <tr key={String(r.id ?? r.period ?? i)}>{columns.map(([key, , render]) => <td key={key} className={/amount|collected|refunded|net|quantity|tickets|places/i.test(key) ? "report-numeric" : undefined}>{render ? render(r) : r[key] ?? '—'}</td>)}</tr>)}</tbody></table>{!rows.length && <p className="report-empty">Chưa có dữ liệu trong bộ lọc này.</p>}</div> }
export function Pager({ page, size, total, onChange }: { page: number; size: number; total: number; onChange: (p: number) => void }) { return <nav className="report-pagination" aria-label="Phân trang dữ liệu"><button className="button" disabled={page === 0} onClick={() => onChange(page - 1)}>Trang trước</button><span>Trang {page + 1} · {count(total)} dòng</span><button className="button" disabled={(page + 1) * size >= total} onClick={() => onChange(page + 1)}>Trang sau</button></nav> }

const activityMetrics = [
  ['confirmedOrders', 'Đơn xác nhận'],
  ['issuedTickets', 'Vé phát hành'],
  ['issuedPlaces', 'Chỗ đã cấp vé'],
  ['cancelledOrders', 'Đơn hủy'],
  ['voidedTickets', 'Vé vô hiệu do hủy'],
  ['voidedPlaces', 'Chỗ vô hiệu do hủy'],
] as const

export function TicketActivityCard({ activity }: { activity?: TicketActivity }) {
  return <ReportCard title="Hoạt động đơn và vé theo kỳ"
    subtitle="Theo thời điểm xác nhận, phát hành, hủy đơn và vô hiệu vé tại Việt Nam. Vé vô hiệu do hủy được xác định bằng mốc vô hiệu khớp mốc hủy đơn.">
    {activity ? <>
      <div className="report-composition">
        <p>Đơn hủy trong kỳ: <strong>{count(activity.totals.cancelledOrders)}</strong></p>
        <p>Vé vô hiệu do hủy trong kỳ: <strong>{count(activity.totals.voidedTickets)} vé · {count(activity.totals.voidedPlaces)} chỗ</strong></p>
      </div>
      <Records rows={activity.rows} columns={[
        ['period', 'Kỳ sự kiện'],
        ...activityMetrics.map(([key, label]): Column => [key, label, row => count(row[key])]),
      ]} />
    </> : <p className="report-empty">Chưa nhận được số liệu hoạt động đơn và vé.</p>}
  </ReportCard>
}
const attentionItems = [
  ['payments', 'UNKNOWN', 'unknownPayments', 'Thanh toán cần đối soát'],
  ['refunds', 'PENDING', 'pendingRefunds', 'Khoản hoàn đang chờ'],
  ['refunds', 'PROCESSING', 'processingRefunds', 'Khoản hoàn đang xử lý'],
  ['refunds', 'UNKNOWN', 'unknownRefunds', 'Khoản hoàn cần đối soát'],
  ['refunds', 'FAILED', 'failedRefunds', 'Khoản hoàn thất bại'],
]

export function Attention({ operations: o, enabled, chart = false }: { operations: Row; enabled: boolean; chart?: boolean }) {
  const max = Math.max(1, ...attentionItems.map(([, , key]) => Number(o[key] ?? 0)))
  return <ReportCard title="Cần kiểm tra">
    {!enabled && <p className="report-warning">Đang tạm dừng đối soát và hoàn tiền tự động.</p>}
    <div className={'report-attention' + (chart ? ' report-attention-chart' : '')}>
      {attentionItems.map(([type, status, key, label]) => <Link key={key} to={'/admin/reports?tab=cash&attention=' + type + '&status=' + status}>
        <span>{label}</span><strong>{count(o[key])} →</strong>
        {chart && <meter aria-hidden="true" value={Number(o[key] ?? 0)} max={max} />}
      </Link>)}
    </div>
    <p className="report-note">Nghĩa vụ hoàn hiện còn: {money(o.outstandingAmount)}. Theo dõi riêng với thu ròng.</p>
  </ReportCard>
}
export function EntriesDrawer({ from, to }: { from: string; to: string }) {
  const [params, setParams] = useSearchParams(), kind = params.get('attention') || params.get('entries') || '', status = params.get('attention') ? params.get('status') || '' : '', page = Number(params.get('entryPage') || 0)
  const active = ['payments', 'refunds'].includes(kind)
  const q = useQuery({ queryKey: ['report-entries', kind, status, from, to, page], enabled: active, retry: false, queryFn: async ({ signal }) => (await apiClient.get<{ items: Row[]; total: number }>('/api/admin/reports/entries', { signal, params: { from, to, type: kind, status, page, size: 20 } })).data })
  function close() { setParams(p => { const n = new URLSearchParams(p); for (const k of ['entries', 'attention', 'status', 'entryPage']) n.delete(k); return n }) }
  return active ? <Sheet title={kind === 'payments' ? 'Các khoản thu' : 'Các khoản hoàn'} eyebrow="CINEMA / TRA CỨU DÒNG TIỀN" onClose={close}><p>{status ? 'Trạng thái hiện tại: ' + state(status) + ' · Không giới hạn ngày phát sinh.' : from + ' – ' + to + ' · Thời điểm xác nhận thành công theo giờ Việt Nam.'}</p>{q.isPending ? <p role="status">Đang tải giao dịch…</p> : q.isError ? <p role="alert">Không tải được giao dịch. <button onClick={() => void q.refetch()}>Thử lại</button></p> : <><Records rows={q.data.items} columns={[["id", "Mã", r => <Link className="text-link" to={'/admin/' + kind + '?id=' + r.id}>{code(kind === 'payments' ? 'TT' : 'HT', r.id)} →</Link>], ["amount", "Số tiền", r => money(r.amount)], ["status", "Trạng thái", r => state(r.status)], [status ? 'createdAt' : 'succeededAt', status ? 'Ngày tạo' : 'Xác nhận', r => time(r[status ? 'createdAt' : 'succeededAt'])]]} /><Pager page={page} size={20} total={q.data.total} onChange={p => setParams(previous => { const n = new URLSearchParams(previous); n.set('entryPage', String(p)); return n })} /></>}</Sheet> : null
}

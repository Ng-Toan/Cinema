import { useEffect, useRef, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { ArrowLeft, ArrowRight, CalendarDays, CreditCard, Monitor, Ticket, Armchair, Trash2, Popcorn } from 'lucide-react'
import QRCode from 'qrcode'
import { apiClient } from '../../shared/api/client'
import { confirmAction } from '../../shared/ui/alerts'
import { authenticatedPost, getAuthEpoch } from '../auth/realSession'
import { CustomerFrame } from './CustomerFrame'
import { money, showTime } from './customerHooks'
import { MoviePoster } from '../movies/MoviePoster'
import './api-orders.css'

type Seat = { code: string; type: string; price: number; ticketStatus: string | null }
type Food = { name: string; quantity: number; price: number }
type Info = { id: string; title: string; posterUrl: string | null; room: string; startAt: string; bookingStatus: string; paymentStatus: string | null; refundStatus: string | null; total: number; legacyMetadata: boolean }
type Presentation = { info: Info; seats: Seat[]; foods: Food[]; ticketCount: number; places: number; showStarted: boolean; showEnded: boolean; electronicTicket: { code: string; payload: string } | null }
type Order = {
  id: string; title: string; startAt: string; state: string; canPay: boolean; paymentEnabled: boolean
  automaticProcessingEnabled: boolean
  generation: number; revision: string; ticketTotal: number; foodTotal: number; total: number
  refundState: string | null; canCancel: boolean; tickets: { code: string; seat: string; status: string }[]; presentation: Presentation
  cancellation: { id: string; amount: number; status: string; succeededAt: string | null } | null
}
type Card = Omit<Presentation, 'foods' | 'electronicTicket'>
type OrderPage = { items: Card[]; total: number; page: number; size: number; tab: string }
const refundLabels: Record<string, string> = { PENDING: 'Đang hoàn', PROCESSING: 'Đang hoàn', UNKNOWN: 'Đang đối soát', FAILED: 'Chưa hoàn được', SUCCEEDED: 'Đã hoàn' }
const bookingLabels: Record<string, string> = { CONFIRMED: 'Đã xác nhận', CANCELLED: 'Đã hủy', EXPIRED: 'Đã hết hạn', PENDING_PAYMENT: 'Chờ thanh toán' }
const paymentLabels: Record<string, string> = { SUCCEEDED: 'Đã thanh toán', PENDING: 'Đang kiểm tra', UNKNOWN: 'Đang đối soát', FAILED: 'Thanh toán thất bại' }
const bookingCode = (id: string) => 'DON-' + id.padStart(3, '0')
const posterSource = (path: string | null | undefined) => path ? new URL(path, import.meta.env.VITE_API_BASE_URL || window.location.origin).href : undefined
const labels: Record<string, string> = {
  READY: 'Chờ thanh toán', CHECKING: 'Đang kiểm tra thanh toán', CONFIRMED: 'Thanh toán thành công',
  FAILED: 'Thanh toán thất bại, đã hủy hoặc hết hạn', LATE_PAYMENT: 'Đã nhận tiền nhưng không thể cấp vé',
  PENDING_PAYMENT: 'Chờ thanh toán', EXPIRED: 'Đã hết hạn', CANCELLED: 'Đã hủy',
}

export function VnpayButton({ booking, generation, revision, onError }: {
  booking: string; generation: number; revision: string; onError: () => void
}) {
  const pending = useRef(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function start() {
    if (pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      const result = await authenticatedPost<{ url: string }>('/api/payments/vnpay/' + booking, { generation, revision })
      window.location.assign(result.url)
    } catch (failure) {
      setError(axios.isAxiosError(failure) ? failure.response?.data?.message || 'Chưa xác định kết quả. Vui lòng xem trạng thái đơn.' : 'Không mở được VNPAY.')
      onError()
      pending.current = false
      setBusy(false)
    }
  }
  return <><button type="button" className="primary vnpay-checkout" disabled={busy} onClick={() => void start()}>
    <CreditCard size={20} aria-hidden="true" /><span>{busy ? 'Đang mở VNPAY…' : 'Thanh toán VNPAY'}</span><ArrowRight size={17} aria-hidden="true" />
  </button>
    {error && <p role="alert">{error}</p>}</>
}

export default function ApiOrdersPage() {
  const { orderId: id } = useParams()
  return <div className="api-orders"><CustomerFrame title={id ? 'Chi tiết đơn' : 'Đơn của tôi'} caption="Theo dõi đơn và xem vé điện tử." privatePage>
    {id ? /^[1-9]\d{0,18}$/.test(id) ? <OrderDetail key={id} id={id} /> : <p role="alert">Mã đơn không hợp lệ.</p> : <OrderList />}
  </CustomerFrame></div>
}

function OrderList() {
  const [params, setParams] = useSearchParams()
  const tab = ['ALL', 'UPCOMING', 'HISTORY'].includes(params.get('tab') || '') ? params.get('tab')! : 'ALL'
  const rawPage = Number(params.get('page') || 0)
  const page = Number.isInteger(rawPage) && rawPage >= 0 && rawPage <= 1000000 ? rawPage : 0
  const query = useQuery({ queryKey: ['api-orders', tab, page], gcTime: 0, refetchInterval: 30000, queryFn: async ({ signal }) =>
    (await apiClient.get<OrderPage>('/api/orders', { signal, params: { tab, page, size: 8 } })).data })
  const search = '?tab=' + tab + '&page=' + page
  return <section className="orders-list" aria-label="Danh sách đơn">
    <nav className="orders-tabs" aria-label="Lọc đơn">{[['ALL', 'Tất cả'], ['UPCOMING', 'Sắp xem'], ['HISTORY', 'Lịch sử']].map(([key, label]) =>
      <button key={key} aria-current={tab === key ? 'page' : undefined} onClick={() => setParams({ tab: key, page: '0' })}>{label}</button>)}</nav>
    {query.isPending && <p role="status">Đang tải đơn…</p>}
    {query.isError && <p role="alert">Không tải được đơn. <button onClick={() => void query.refetch()}>Thử lại</button></p>}
    {query.data && (query.data.items.length ? <ul className="orders-cards">{query.data.items.map(order => <li className="orders-card" key={order.info.id}>
      <div className="orders-poster"><MoviePoster src={posterSource(order.info.posterUrl)} alt={'Poster ' + order.info.title} loading="lazy" /></div>
      <div className="orders-card-info"><small>{bookingCode(order.info.id)}</small><h2>{order.info.title}</h2>
        <div className="orders-meta"><span><CalendarDays />{showTime(order.info.startAt)}</span><span><Monitor />{order.info.room}</span>
          <span><Armchair />{order.seats.map(s => s.code).join(', ') || 'Chưa có ghế'}</span><span><Ticket />{order.ticketCount} vé{order.places !== order.ticketCount && ` · ${order.places} chỗ`}</span></div>
        {order.showStarted && <small>Suất đã bắt đầu · Thông tin lịch sử</small>}</div>
      <div className="orders-card-status"><span className={'orders-badge status-' + order.info.bookingStatus}>{bookingLabels[order.info.bookingStatus]}</span>
        {order.info.paymentStatus && order.info.bookingStatus === 'PENDING_PAYMENT' && <small>{paymentLabels[order.info.paymentStatus]}</small>}
        {order.info.refundStatus && <small>Hoàn tiền · {refundLabels[order.info.refundStatus]}</small>}<strong>{money(order.info.total)}</strong></div>
      <Link className="orders-detail-link" to={'/orders/' + order.info.id + search}>Xem chi tiết <ArrowRight size={17} /></Link>
    </li>)}</ul> : <p className="orders-empty">{tab === 'ALL' ? 'Bạn chưa có đơn đã thanh toán.' : 'Không có đơn đã thanh toán trong mục này.'} <Link to="/showtimes">Xem lịch chiếu</Link></p>)}
    {query.data && query.data.total > 0 && <nav className="orders-pagination" aria-label="Phân trang đơn">
      <button disabled={page === 0} onClick={() => setParams({ tab, page: String(page - 1) })}>Trang trước</button>
      <span>Trang {page + 1} · {query.data.total} đơn</span><button disabled={(page + 1) * query.data.size >= query.data.total} onClick={() => setParams({ tab, page: String(page + 1) })}>Trang sau</button></nav>}
  </section>
}

function OrderDetail({ id }: { id: string }) {
  const [params] = useSearchParams()
  const back = '/orders' + (params.size ? '?' + params.toString() : '')
  const client = useQueryClient()
  const pendingCancel = useRef(false)
  const mounted = useRef(false)
  useEffect(() => {
    mounted.current = true
    return () => { mounted.current = false }
  }, [])
  const [cancelError, setCancelError] = useState('')
  const [cancelling, setCancelling] = useState(false)
  const query = useQuery({
    queryKey: ['api-order', id], gcTime: 0, retry: false,
    queryFn: async ({ signal }) => (await apiClient.get<Order>('/api/orders/' + id, { signal })).data,
    refetchInterval: query => query.state.data?.state === 'CHECKING' ||
      ['PENDING', 'PROCESSING', 'UNKNOWN'].includes(query.state.data?.refundState ?? '') ? 4000 :
      query.state.data?.presentation?.electronicTicket ? 30000 : false,
  })
  const order = query.data
  if (!order) return query.isPending ? <p role="status">Đang kiểm tra thanh toán…</p> :
    <p role="alert">Không tải được đơn này. <button onClick={() => void query.refetch()}>Thử lại</button> · <Link to="/orders">Về đơn của tôi</Link></p>
  async function cancel(amount: number) {
    if (pendingCancel.current) return
    pendingCancel.current = true
    const epoch = getAuthEpoch()
    const confirmed = await confirmAction(
      'Hủy đơn đặt vé?',
      'Số tiền yêu cầu hoàn là ' + money(amount) + ', gồm toàn bộ vé và bắp nước đã thanh toán.',
      'Xác nhận hủy đơn',
    )
    if (!confirmed || !mounted.current || getAuthEpoch() !== epoch) {
      pendingCancel.current = false
      return
    }
    setCancelling(true)
    setCancelError('')
    try {
      const cancellation = await authenticatedPost<NonNullable<Order['cancellation']>>('/api/orders/' + id + '/cancel', {})
      await client.cancelQueries({ queryKey: ['api-order', id] })
      client.setQueryData<Order>(['api-order', id], current => current && {
        ...current, state: 'CANCELLED', canCancel: false, canPay: false, cancellation, refundState: cancellation.status,
        tickets: current.tickets.map(ticket => ({ ...ticket, status: 'VOID' })),
        presentation: { ...current.presentation, info: { ...current.presentation.info, bookingStatus: 'CANCELLED' }, electronicTicket: null },
      })
    } catch (failure) {
      setCancelError(axios.isAxiosError(failure) ? failure.response?.data?.message || 'Chưa nhận được kết quả hủy. Vui lòng kiểm tra lại đơn.' : 'Không thể hủy đơn.')
    } finally {
      await client.invalidateQueries({ queryKey: ['api-orders'] })
      await query.refetch({ cancelRefetch: true })
      pendingCancel.current = false
      setCancelling(false)
    }
  }
  const p = order.presentation
  return <><Link className="orders-back" to={back}><ArrowLeft size={17} />Quay lại đơn của tôi</Link>
    <div className="orders-detail-grid"><section className="orders-summary">
    {query.isError && <p role="alert">Chưa tải được trạng thái mới. QR tạm ẩn cho đến khi kiểm tra lại. <button onClick={() => void query.refetch()}>Thử lại</button></p>}
    <div className="orders-purchase"><div className="orders-detail-poster"><MoviePoster src={posterSource(p?.info.posterUrl)} alt={'Poster ' + (p?.info.title || order.title)} /></div>
    <div className="orders-purchase-info"><small>{bookingCode(id)}</small><h2>{p?.info.title || order.title}</h2>
    <div className="orders-meta"><span><CalendarDays />{showTime(p?.info.startAt || order.startAt)}</span><span><Monitor />{p?.info.room}</span></div>
    <p className="orders-seat-line"><Armchair size={18} />Ghế: {p?.seats.map(s => <span className="orders-seat" key={s.code}>{s.code} <small>{s.type}</small></span>)}</p>
    <div className="orders-foods"><Popcorn size={18} /><span>Bắp &amp; nước: {p?.foods.length ? p.foods.map((f, i) => <span key={i}>{f.name} ×{f.quantity}{i < p.foods.length - 1 ? '; ' : ''}</span>) : 'Không'}</span></div>
    <dl className="orders-prices"><div><dt>Tiền vé ({p?.ticketCount ?? order.tickets.length} vé{p && p.places !== p.ticketCount ? ` · ${p.places} chỗ` : ''})</dt><dd>{money(order.ticketTotal)}</dd></div>
      {p?.foods.map((f, i) => <div key={i}><dt>{f.name} ×{f.quantity}</dt><dd>{money(f.price * f.quantity)}</dd></div>)}
      <div><dt>Tiền bắp &amp; nước</dt><dd>{money(order.foodTotal)}</dd></div><div className="orders-total"><dt>Tổng thanh toán</dt><dd>{money(order.total)}</dd></div></dl>
    <p role="status">Đơn · <span className={'orders-badge status-' + p?.info.bookingStatus}>{p ? bookingLabels[p.info.bookingStatus] : labels[order.state]}</span></p>
    <p>Thanh toán · <strong>{p?.info.paymentStatus ? paymentLabels[p.info.paymentStatus] : 'Chưa thanh toán'}</strong></p>
    </div></div>
    {p?.showStarted && <p className="orders-notice">Suất đã bắt đầu; hệ thống chưa xác nhận việc vào rạp. QR của vé hợp lệ được hiển thị đến khi suất kết thúc.</p>}
    {p?.info.legacyMetadata && <p className="orders-notice">Đơn cũ chưa lưu tên phim/phòng tại lúc mua; hai thông tin này lấy từ lịch hiện có. Giá vé và món dùng dữ liệu đã lưu của đơn.</p>}
    {order.state === 'CHECKING' && <p>Trạng thái sẽ cập nhật khi có kết quả từ VNPAY. Bạn có thể quay lại đơn này sau.</p>}
    {order.automaticProcessingEnabled === false && (order.state === 'CHECKING' || order.refundState) &&
      <p role="status">Đối soát tự động đang tạm dừng. Khoản thanh toán hoặc hoàn tiền chưa xác nhận sẽ giữ nguyên trạng thái.</p>}
    {order.refundState && <p role="status">Hoàn tiền · {refundLabels[order.refundState]}
      {order.cancellation && ' · ' + money(order.cancellation.amount)}
      {order.cancellation?.succeededAt && ' · ' + showTime(order.cancellation.succeededAt)}
    </p>}
    {order.canCancel && <button type="button" className="orders-cancel" disabled={cancelling} onClick={() => void cancel(order.total)}>
      <Trash2 size={16} />{cancelling ? 'Đang hủy…' : 'Hủy đơn'}
    </button>}
    {cancelError && order.state !== 'CANCELLED' && <p role="alert">{cancelError}</p>}
    {order.canPay && <VnpayButton booking={id} generation={order.generation} revision={order.revision} onError={() => void query.refetch()} />}
    </section><section className="orders-electronic" aria-label="Vé điện tử"><h2><Ticket size={25} />Vé điện tử</h2>
      {p?.electronicTicket && !cancelling && !query.isError ? <><TicketQr ticket={p.electronicTicket} /><p className="orders-code-label">Mã vé</p><strong className="orders-common-code">{p.electronicTicket.code}</strong>
        <p>{p.ticketCount} vé · {p.places} chỗ · {p.seats.map(s => s.code).join(', ')}</p><p className="orders-ticket-note">QR chứa thông tin đơn. Quét bằng ứng dụng ngoài chỉ đọc nội dung, không xác nhận vào rạp.</p></> :
        <p className="orders-no-ticket">{order.state === 'CANCELLED' ? 'Vé đã hủy' : p?.showEnded ? 'Suất đã kết thúc · Không còn QR xuất trình' : 'Chưa có vé điện tử để xuất trình'}</p>}
    </section></div></>
}

function TicketQr({ ticket }: { ticket: { code: string; payload: string } }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const [error, setError] = useState(false)
  useEffect(() => {
    let active = true
    let observer: ResizeObserver | undefined
    if (canvas.current) {
      const element = canvas.current
      const level = new TextEncoder().encode(ticket.payload).length > 1000 ? 'L' : 'M'
      void QRCode.toCanvas(element, ticket.payload, { scale: 6, margin: 4, errorCorrectionLevel: level })
        .catch(() => QRCode.toCanvas(element, ticket.payload, { scale: 6, margin: 4, errorCorrectionLevel: 'L' }))
        .then(() => {
          if (!active || !element.parentElement) return
          // Keep every QR module an integer number of CSS pixels when shrinking.
          // Fractional downscaling makes dense Unicode tickets hard to decode.
          const parent = element.parentElement
          const modules = element.width / 6
          const fit = () => {
            const size = modules * Math.max(1, Math.floor(parent.clientWidth / modules))
            element.style.width = size + 'px'
            element.style.height = size + 'px'
          }
          fit()
          observer = new ResizeObserver(fit)
          observer.observe(parent)
        })
        .catch(() => { if (active) setError(true) })
    }
    return () => { active = false; observer?.disconnect() }
  }, [ticket.payload])
  return <div className="orders-qr">{error ? <p role="alert">Nội dung vượt khả năng tạo QR. Thông tin đơn vẫn được giữ đầy đủ ở bên cạnh.</p> : <canvas ref={canvas} aria-label="Mã QR chung của đơn" />}</div>
}

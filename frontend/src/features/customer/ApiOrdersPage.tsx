import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { ArrowRight, CreditCard } from 'lucide-react'
import QRCode from 'qrcode'
import { apiClient } from '../../shared/api/client'
import { confirmAction } from '../../shared/ui/alerts'
import { authenticatedPost, getAuthEpoch } from '../auth/realSession'
import { CustomerFrame } from './CustomerFrame'
import { money, showTime } from './customerHooks'

type Ticket = { code: string; seat: string; status: string }
type Order = {
  id: string; title: string; startAt: string; state: string; canPay: boolean; paymentEnabled: boolean
  automaticProcessingEnabled: boolean
  generation: number; revision: string; ticketTotal: number; foodTotal: number; total: number
  refundState: string | null; canCancel: boolean; tickets: Ticket[]
  cancellation: { id: string; amount: number; status: string; succeededAt: string | null } | null
}
type Card = { id: string; title: string; startAt: string; status: string }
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
  return <CustomerFrame title={id ? 'Chi tiết đơn đặt vé' : 'Đơn của tôi'} caption="Theo dõi đơn và xem vé điện tử." privatePage>
    {id ? /^[1-9]\d{0,18}$/.test(id) ? <OrderDetail key={id} id={id} /> : <p role="alert">Mã đơn không hợp lệ.</p> : <OrderList />}
  </CustomerFrame>
}

function OrderList() {
  const query = useQuery({ queryKey: ['api-orders'], gcTime: 0, queryFn: async ({ signal }) =>
    (await apiClient.get<Card[]>('/api/orders', { signal })).data })
  return <section className="surface">
    {query.isPending && <p role="status">Đang tải đơn…</p>}
    {query.isError && <p role="alert">Không tải được đơn. <button onClick={() => void query.refetch()}>Thử lại</button></p>}
    {query.data && (query.data.length ? <ul>{query.data.map(order => <li key={order.id}>
      <Link to={'/orders/' + order.id}>{order.title} · {showTime(order.startAt)} · {labels[order.status]}</Link>
    </li>)}</ul> : <p>Bạn chưa có đơn đặt vé.</p>)}
  </section>
}

function OrderDetail({ id }: { id: string }) {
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
      ['PENDING', 'PROCESSING', 'UNKNOWN'].includes(query.state.data?.refundState ?? '') ? 4000 : false,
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
      })
    } catch (failure) {
      setCancelError(axios.isAxiosError(failure) ? failure.response?.data?.message || 'Chưa nhận được kết quả hủy. Vui lòng kiểm tra lại đơn.' : 'Không thể hủy đơn.')
    } finally {
      await query.refetch({ cancelRefetch: true })
      pendingCancel.current = false
      setCancelling(false)
    }
  }
  const refundLabels: Record<string, string> = {
    PENDING: 'Đang hoàn', PROCESSING: 'Đang hoàn', UNKNOWN: 'Đang đối soát',
    FAILED: 'Chưa hoàn được', SUCCEEDED: 'Đã hoàn',
  }
  return <section className="surface">
    <Link to="/orders">Đơn của tôi</Link>
    <h2>{order.title}</h2><p>{showTime(order.startAt)} · Mã đơn {order.id}</p>
    <p role="status"><strong>{labels[order.state]}</strong></p>
    {order.state === 'CHECKING' && <p>Trạng thái sẽ cập nhật khi có kết quả từ VNPAY. Bạn có thể quay lại đơn này sau.</p>}
    {order.automaticProcessingEnabled === false && (order.state === 'CHECKING' || order.refundState) &&
      <p role="status">Đối soát tự động đang tạm dừng. Khoản thanh toán hoặc hoàn tiền chưa xác nhận sẽ giữ nguyên trạng thái.</p>}
    {order.refundState && <p role="status">Hoàn tiền · {refundLabels[order.refundState]}
      {order.cancellation && ' · ' + money(order.cancellation.amount)}
      {order.cancellation?.succeededAt && ' · ' + showTime(order.cancellation.succeededAt)}
    </p>}
    {order.canCancel && <button type="button" disabled={cancelling} onClick={() => void cancel(order.total)}>
      {cancelling ? 'Đang hủy…' : 'Hủy đơn'}
    </button>}
    {cancelError && order.state !== 'CANCELLED' && <p role="alert">{cancelError}</p>}
    <dl><dt>Tiền vé</dt><dd>{money(order.ticketTotal)}</dd><dt>Tiền bắp &amp; nước</dt><dd>{money(order.foodTotal)}</dd>
      <dt>Tổng đơn</dt><dd>{money(order.total)}</dd></dl>
    {order.canPay && <VnpayButton booking={id} generation={order.generation} revision={order.revision} onError={() => void query.refetch()} />}
    {order.tickets.length > 0 && <section aria-label="Vé điện tử"><h3>Vé điện tử</h3>
      {order.tickets.map(ticket => <TicketQr key={ticket.code} ticket={ticket} />)}
    </section>}
  </section>
}

function TicketQr({ ticket }: { ticket: Ticket }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    if (canvas.current) void QRCode.toCanvas(canvas.current, ticket.code, { width: 180 }).catch(() => {})
  }, [ticket.code])
  return <article><h4>Ghế {ticket.seat}</h4><p>{ticket.status === 'VALID' ? 'Vé hợp lệ' : 'Vé đã hủy'}</p>
    {ticket.status === 'VALID' && <canvas ref={canvas} aria-label={'Mã QR vé ghế ' + ticket.seat} />}
    <p><code>{ticket.code}</code></p>
  </article>
}

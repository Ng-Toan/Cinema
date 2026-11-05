import { useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { CupSoda, Popcorn } from 'lucide-react'
import { apiClient } from '../../shared/api/client'
import { authenticatedPost } from '../auth/realSession'
import { money } from './customerHooks'
import { VnpayButton } from './ApiOrdersPage'
import './api-booking-food.css'

type Product = { id: string; name: string; category: string; description: string; price: number; imageKey: string | null }
type Lot = { id: number; productId: string; name: string; quantity: number; price: number }
type Order = { revision: string; items: Lot[]; ticketTotal: number; foodTotal: number; total: number }
type Quote = { productId: string; name: string; added: number; price: number }
type Result = { order: Order; quote: Quote[] }
const categories: Record<string, string> = { POPCORN: 'Bắp', DRINK: 'Nước', COMBO: 'Combo' }
const foodPath = (booking: string) => '/api/seat-holds/' + booking + '/foods'
const orderKey = (booking: string, generation: number) => ['booking-food', booking, generation]

function useFoodOrder(booking: string, generation: number) {
  return useQuery({
    queryKey: orderKey(booking, generation), gcTime: 0,
    queryFn: async ({ signal }) => (await apiClient.get<Order>(foodPath(booking), { signal })).data,
  })
}

export default function ApiBookingFood({ booking, generation, paymentLocked, onSaved }: {
  booking: string; generation: number; paymentLocked: boolean; onSaved: () => void
}) {
  const cache = useQueryClient()
  const orderQuery = useFoodOrder(booking, generation)
  const menu = useQuery({ queryKey: ['food-menu'], queryFn: async () => (await apiClient.get<Product[]>('/api/foods')).data })
  const [pendingQuote, setPendingQuote] = useState<{ quantities: Record<string, number>; revision: string; quote: Quote[] } | null>(null)
  const inFlight = useRef(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const order = orderQuery.data

  if (!order || !menu.data) {
    return orderQuery.isError || menu.isError
      ? <p role="alert">Không tải được món hoặc đơn đặt vé. <button onClick={() => { void orderQuery.refetch(); void menu.refetch() }}>Thử lại</button></p>
      : <p role="status">Đang tải bắp &amp; nước…</p>
  }

  const current: Record<string, number> = {}
  for (const lot of order.items) current[lot.productId] = (current[lot.productId] || 0) + lot.quantity
  const count = Object.values(current).reduce((sum, quantity) => sum + quantity, 0)
  const prices = new Map(menu.data.map(product => [product.id, product.price]))
  const availableIds = new Set(menu.data.map(product => product.id))
  const unavailable = [...new Map(order.items.filter(lot => !availableIds.has(lot.productId)).map(lot => [lot.productId, lot])).values()]

  function adjust(id: string, amount: number) {
    if (!order) return
    void save({ ...current, [id]: (current[id] || 0) + amount }, order.revision, { [id]: prices.get(id) })
  }

  async function save(quantities: Record<string, number>, revision: string, confirmedPrices: Record<string, number | undefined>) {
    if (inFlight.current || paymentLocked) return
    inFlight.current = true
    setBusy(true)
    setError('')
    try {
      const result = await authenticatedPost<Result>(foodPath(booking), { revision, generation, quantities, confirmedPrices }, 'PATCH')
      const key = orderKey(booking, generation)
      await cache.cancelQueries({ queryKey: key, exact: true })
      cache.setQueryData(key, result.order)
      setPendingQuote(result.quote.length ? { quantities, revision: result.order.revision, quote: result.quote } : null)
      if (result.quote.length) void menu.refetch()
      else onSaved()
    } catch (failure) {
      setError(axios.isAxiosError(failure) ? failure.response?.data?.message || 'Không thể lưu món.' : 'Không thể lưu món.')
      setPendingQuote(null)
      await Promise.all([orderQuery.refetch(), menu.refetch()])
      onSaved()
    } finally {
      inFlight.current = false
      setBusy(false)
    }
  }

  function counter(id: string, name: string, canAdd: boolean) {
    const quantity = current[id] || 0
    return <div className="food-counter">
      <button type="button" aria-label={'Giảm ' + name} disabled={paymentLocked || busy || !!pendingQuote || !quantity} onClick={() => adjust(id, -1)}>−</button>
      <span aria-live="polite">{quantity}</span>
      <button type="button" aria-label={'Thêm ' + name} disabled={paymentLocked || busy || !!pendingQuote || !canAdd || count >= 10} onClick={() => adjust(id, 1)}>+</button>
    </div>
  }

  return <div className="booking-food">
    <h2>Chọn bắp &amp; nước</h2>
    {paymentLocked && <p role="status">Đơn đang thanh toán. Ghế và món đã được chốt.</p>}
    <p>Tối đa 10 món mỗi đơn · Đã chọn {count}/10</p>
    {!menu.data.length && <p>Hiện chưa có món đang bán.</p>}
    <ul className="food-menu">
      {menu.data.map(product => <li key={product.id}>
        <span className="food-image" aria-hidden="true">
          {product.category === 'DRINK' ? <CupSoda size={25} /> : <Popcorn size={25} />}
          {product.imageKey && /^[a-f0-9-]{36}$/.test(product.imageKey) && <img alt="" src={new URL('/api/movie-assets/' + product.imageKey, import.meta.env.VITE_API_BASE_URL || window.location.origin).href} onError={e => { e.currentTarget.hidden = true }} />}
        </span>
        <div><strong>{product.name}</strong><p>{categories[product.category]} · {money(product.price)}</p>
          {product.description && <p>{product.description}</p>}</div>
        {counter(product.id, product.name, true)}
      </li>)}
      {unavailable.map(lot => <li key={lot.productId}>
        <div><strong>{lot.name}</strong><p>Đã ngừng bán · Có thể giảm số lượng</p></div>
        {counter(lot.productId, lot.name, false)}
      </li>)}
    </ul>
    {pendingQuote && !paymentLocked && <div className="food-quote">
      <p role="status">Giá đã thay đổi. Xác nhận giá mới cho phần thêm.</p>
      <ul>{pendingQuote.quote.map(quote => <li key={quote.productId}>{quote.name} × {quote.added} · {money(quote.price)}/món</li>)}</ul>
      <div className="food-actions">
        <button className="primary" disabled={busy} onClick={() => void save(pendingQuote.quantities, pendingQuote.revision,
          Object.fromEntries(pendingQuote.quote.map(quote => [quote.productId, quote.price])))}>Xác nhận giá mới</button>
        <button disabled={busy} onClick={() => setPendingQuote(null)}>Hủy thêm món</button>
      </div>
    </div>}
    {busy && <p role="status">Đang cập nhật món…</p>}
    {error && <p role="alert">{error}</p>}
  </div>
}

export function BookingFoodSummary({ booking, generation, draftTicketTotal }: {
  booking: string; generation: number; draftTicketTotal?: number
}) {
  const query = useFoodOrder(booking, generation)
  const order = query.data
  if (!order) return <p role="status">{query.isError ? 'Chưa tải được chi tiết bắp & nước.' : 'Đang tải chi tiết đơn…'}</p>
  const editingSeats = draftTicketTotal !== undefined
  const ticketTotal = draftTicketTotal ?? order.ticketTotal
  const total = editingSeats ? ticketTotal + order.foodTotal : order.total

  return <section className="food-totals api-hold-selection" aria-label="Tổng tiền" aria-live="polite">
    <h3>Bắp &amp; nước</h3>
    {order.items.length ? <ul>{order.items.map(lot => <li key={lot.id}>
      <span><strong>{lot.name}</strong><small>{lot.quantity} × {money(lot.price)}</small></span>
      <span>{money(lot.quantity * lot.price)}</span>
    </li>)}</ul> : <p>Chưa chọn món</p>}
    <dl><div><dt>{editingSeats ? 'Tiền vé tạm tính' : 'Tiền vé'}</dt><dd>{money(ticketTotal)}</dd></div>
      <div><dt>Tiền bắp &amp; nước</dt><dd>{money(order.foodTotal)}</dd></div>
    </dl>
    <div className="api-hold-total"><span>{editingSeats ? 'Tổng tạm tính' : 'Tổng tiền đơn'}</span><strong>{money(total)}</strong></div>
    {!editingSeats && <VnpayButton booking={booking} generation={generation} revision={order.revision}
      onError={() => void query.refetch()} />}
  </section>
}

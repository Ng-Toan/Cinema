import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Client } from '@stomp/stompjs'
import { ArrowLeftRight, X } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../shared/api/client'
import { authenticatedPost } from '../auth/realSession'
import { CustomerFrame } from './CustomerFrame'
import { money } from './customerHooks'
import ApiBookingFood, { BookingFoodSummary } from './ApiBookingFood'
import './api-seat-hold.css'

type Seat = { id: string; code: string; row: string; number: number; places: number; type: string; price: number; status: 'AVAILABLE' | 'HELD' | 'SOLD' | 'BLOCKED' }
type Order = { id: string; expiresAt: string; generation: number; total: number; seats: string[]; paymentLocked: boolean }
type Snapshot = { title: string; room: string; startAt: string; closesAt: string; serverNow: string; open: boolean; version: string; seats: Seat[]; order: Order | null }
const path = '/api/seat-holds'
const states = { AVAILABLE: 'Trống', HELD: 'Đang giữ', SOLD: 'Đã bán', BLOCKED: 'Bảo trì' }
const seatType = (type: string) => type === 'Đôi' ? 'Couple' : type
const showDate = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'full', timeZone: 'Asia/Ho_Chi_Minh' })
const showClock = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh' })

export default function ApiBookingPage() {
  const [params] = useSearchParams()
  const show = params.get('showtimeId') || ''
  return <CustomerFrame title="Đặt vé" caption="Chọn ghế và bắp nước cho suất chiếu của bạn." privatePage>
    {/^[1-9][0-9]{0,18}$/.test(show) ? <SeatHold key={show} show={show} /> :
      <p role="alert">Suất chiếu không hợp lệ. <Link to="/showtimes">Xem lịch chiếu</Link></p>}
  </CustomerFrame>
}

function SeatHold({ show }: { show: string }) {
  const query = useQuery({
    queryKey: ['seat-hold', show],
    queryFn: async ({ signal }) => {
      const response = await apiClient.get<Snapshot>(path + '/showtimes/' + show, { signal })
      return { ...response.data, receivedAt: Date.now() }
    },
    refetchInterval: 5000, retry: false, gcTime: 0,
  })
  const { refetch } = query
  const [now, setNow] = useState(Date.now)
  const [draft, setDraft] = useState<string[]>([])
  const [editing, setEditing] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const lastRequest = useRef<{ body: string; key: string }>(null)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 500)
    return () => clearInterval(timer)
  }, [])
  useEffect(() => {
    const socket = new URL('/ws/seats', import.meta.env.VITE_API_BASE_URL || window.location.origin)
    socket.protocol = socket.protocol === 'https:' ? 'wss:' : 'ws:'
    const client = new Client({ brokerURL: socket.href, reconnectDelay: 2000, onConnect: () => {
      client.subscribe('/topic/seats/' + show, () => void refetch())
      void refetch()
    } })
    client.activate()
    return () => { void client.deactivate() }
  }, [show, refetch])
  const data = query.data
  useEffect(() => {
    if (!data || (data.order && data.order.generation !== editing)) return
    const owned = new Set(data.order?.seats)
    const allowed = new Set(data.seats.filter(seat => seat.status === 'AVAILABLE' ||
      (seat.status === 'HELD' && owned.has(seat.id))).map(seat => seat.id))
    if (draft.every(id => allowed.has(id))) return
    const timer = setTimeout(() => {
      setDraft(current => current.filter(id => allowed.has(id)))
      setMessage('Có ghế đã được người khác giữ hoặc vừa ngừng phục vụ. Lựa chọn đã được cập nhật.')
    }, 0)
    return () => clearTimeout(timer)
  }, [data, draft, editing])
  if (!data) return query.isPending ? <p role="status">Đang tải sơ đồ ghế…</p> :
    <p role="alert">Không tải được sơ đồ ghế. <button onClick={() => void refetch()}>Thử lại</button> · <Link to="/showtimes">Chọn suất khác</Link></p>

  const serverNow = Date.parse(data.serverNow) + Math.max(0, now - data.receivedAt)
  const order = data.order && Date.parse(data.order.expiresAt) > serverNow ? data.order : null
  const isEditing = !order || (!order.paymentLocked && order.generation === editing)
  const salesOpen = data.open && Date.parse(data.closesAt) > serverNow
  const own = new Set(order?.seats)
  const canSelect = (seat: Seat) => seat.status === 'AVAILABLE' || (seat.status === 'HELD' && own.has(seat.id))
  const selected = data.seats.filter(seat => isEditing ? draft.includes(seat.id) && canSelect(seat) : own.has(seat.id))
  const selectedIds = selected.map(seat => seat.id)
  const selectedTicketTotal = selected.reduce((total, seat) => total + seat.price, 0)
  const places = selected.reduce((sum, seat) => sum + seat.places, 0)
  const remaining = order ? Math.max(0, Math.ceil((Date.parse(order.expiresAt) - serverNow) / 1000)) : 0
  const rows = [...new Set(data.seats.map(seat => seat.row))]
  const rowWidth = Math.max(1, ...data.seats.map(seat => seat.number + seat.places - 1))
  const aisles = rowWidth === 20 ? [5, 17] : rowWidth === 16 ? [4, 14] : rowWidth === 12 ? [7] : []
  const groups = [1, ...aisles, rowWidth + 1]
  const columns = groups.slice(1).map((end, index) => `repeat(${end - groups[index]}, minmax(0, 1fr))`).join(' var(--booking-aisle) ')
  const prices = new Map(data.seats.filter(seat => seat.price > 0).map(seat => [seat.type, seat.price]))
  function toggle(seat: Seat) {
    setMessage('')
    if (selectedIds.includes(seat.id)) setDraft(selectedIds.filter(id => id !== seat.id))
    else if (places + seat.places <= 8) setDraft([...selectedIds, seat.id])
    else setMessage('Mỗi đơn tối đa 8 chỗ. Một ghế Couple tính hai chỗ.')
  }
  async function save(release = false) {
    if (busy) return
    setBusy(true)
    setMessage('')
    const url = order ? path + '/' + order.id + (release ? '/release' : '') : path + '/showtimes/' + show
    const body = { seats: release ? undefined : selectedIds, generation: order?.generation, showVersion: order ? undefined : data?.version }
    const signature = JSON.stringify([url, body])
    if (lastRequest.current?.body !== signature) lastRequest.current = { body: signature, key: crypto.randomUUID() }
    try {
      await authenticatedPost(url, body, order && !release ? 'PATCH' : 'POST', lastRequest.current.key)
      lastRequest.current = null
      setDraft([])
      setEditing(null)
    } catch (error) {
      const response = (error as { response?: { data?: { message?: string }; status?: number } }).response
      if (response?.status && response.status < 500) lastRequest.current = null
      setMessage(response?.data?.message || 'Chưa xác nhận được kết quả. Vui lòng thử lại.')
    } finally {
      await refetch()
      setBusy(false)
    }
  }

  return <div className="booking-grid">
    <section className="surface booking-content">
      {order && !isEditing ? <ApiBookingFood key={order.id + "/" + order.generation} booking={order.id} generation={order.generation}
        paymentLocked={order.paymentLocked} onSaved={() => void refetch()} /> : <><h2>Chọn vị trí</h2>
      <p>Chọn tối đa 8 chỗ. Couple chiếm hai chỗ và có giá theo đôi.</p>
      {!salesOpen && <p role="status">Suất đã đóng bán. <Link to="/showtimes">Chọn suất khác</Link></p>}
      {query.isError && <p role="alert">Chưa cập nhật được sơ đồ. <button onClick={() => void refetch()}>Tải lại</button></p>}
      <div className="seat-pan" tabIndex={0} aria-label="Sơ đồ ghế">
        <div className="api-hold-map" style={{ minWidth: rowWidth * 25 + aisles.length * 18 + 34 }}><div className="screen-label">MÀN HÌNH</div>
          {rows.map(row => {
            const seats = data.seats.filter(seat => seat.row === row)
            return <div className="api-hold-row" key={row} style={{ gridTemplateColumns: `14px ${columns} 14px` }}><strong>{row}</strong>{seats.map(seat => {
              const picked = selectedIds.includes(seat.id)
              const label = own.has(seat.id) ? 'Bạn đang giữ' : states[seat.status]
              return <button key={seat.id} type="button" className={'seat seat-' + (picked ? 'selected' : seat.status.toLowerCase())}
                data-seat-type={seat.type}
                style={{ gridColumn: `${seat.number + 1 + aisles.filter(start => seat.number >= start).length} / span ${seat.places}` }}
                aria-label={`${seat.code}, ${seatType(seat.type)}, ${money(seat.price)}, ${label}`}
                title={`${seatType(seat.type)} · ${money(seat.price)} · ${label}`} aria-pressed={picked}
                disabled={!salesOpen || busy || !isEditing || !canSelect(seat)} onClick={() => toggle(seat)}>{seat.code}</button>
            })}<strong>{row}</strong></div>
          })}
        </div>
      </div>
      <div className="api-hold-key">
        <h3>Loại ghế và giá</h3>
        <ul className="seat-legend">{[...prices].map(([type, price]) => <li key={type}>
          <i className="hold-type-swatch" data-seat-type={type} aria-hidden="true" />
          {seatType(type)} · {money(price)}/{type === 'Đôi' ? 'đôi' : 'chỗ'}
        </li>)}</ul>
        <h3>Trạng thái</h3>
        <ul className="seat-legend">{[...Object.entries(states), ['SELECTED', 'Đang chọn']].map(([state, label]) =>
          <li key={state}><i className={'hold-legend-' + state.toLowerCase()} aria-hidden="true" />{label}</li>
        )}</ul>
      </div>
      </>}
      {message && <p role="alert">{message}</p>}
    </section>
    <aside className="api-hold-sidebar">
      <div className="surface booking-summary api-hold-summary">
        <h2>{order ? 'Đơn chờ thanh toán' : 'Lựa chọn của bạn'}</h2>
        <section className="api-hold-ticket" aria-label="Thông tin suất chiếu">
          <p className="eyebrow">PHIM CHIẾU RẠP</p>
          <h3>{data.title}</h3>
          <dl>
            <div><dt>Ngày chiếu</dt><dd>{showDate.format(new Date(data.startAt))}</dd></div>
            <div><dt>Giờ chiếu</dt><dd>{showClock.format(new Date(data.startAt))}</dd></div>
            <div><dt>Phòng chiếu</dt><dd>{data.room}</dd></div>
          </dl>
        </section>
        {order && <><p>Mã đơn {order.id}</p><p className="hold-timer" role="timer">Còn {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, '0')}</p><p><Link to={'/orders/' + order.id}>Xem trạng thái đơn</Link></p></>}
        {data.order && !order && <p role="status">Lượt giữ ghế đã hết hạn.</p>}
        <section className="api-hold-selection" aria-label="Ghế đã chọn">
          <h3>Ghế ngồi <span>{places} chỗ</span></h3>
          {selected.length ? <ul>{selected.map(seat => <li key={seat.id}>
            <span><strong>{seat.code}</strong><small>{seatType(seat.type)} · {seat.places} chỗ</small></span>
            <span>{money(seat.price)}</span>
          </li>)}</ul> : <p>Chưa chọn ghế</p>}
        </section>
        {order ? <BookingFoodSummary booking={order.id} generation={order.generation}
          draftTicketTotal={isEditing ? selectedTicketTotal : undefined} /> :
          <div className="api-hold-total"><span>Tạm tính</span>
            <strong>{money(selectedTicketTotal)}</strong></div>}
        {isEditing && <button className="primary" disabled={busy || !salesOpen || !places} onClick={() => void save()}>{order ? 'Lưu ghế mới' : 'Đặt vé'}</button>}
      </div>
      {order && <div className="api-hold-actions" role="group" aria-label="Thao tác giữ ghế">
        {!isEditing && <button type="button" disabled={busy || !salesOpen || order.paymentLocked}
          onClick={() => { setDraft(order.seats); setEditing(order.generation) }}><ArrowLeftRight size={16} aria-hidden="true" />Đổi ghế</button>}
        <button type="button" disabled={busy || order.paymentLocked} onClick={() => void save(true)}>
          <X size={16} aria-hidden="true" />Bỏ giữ ghế
        </button>
      </div>}
    </aside>
  </div>
}

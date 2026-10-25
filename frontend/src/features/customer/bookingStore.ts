import { products, seats } from './demoFixtures.ts'
import type { Movie, Showtime } from '../movies/catalogueTypes.ts'
// Proposed frontend state machine, not a server contract or financial authority.
export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'FAILED' | 'CANCELLED' | 'EXPIRED' | 'REFUND_PENDING' | 'REFUNDED' | 'REFUND_FAILED'
export type Outcome = 'success' | 'failure' | 'cancel' | 'pending' | 'expired'
export type SeatSnapshot = { id: string; label: string; price: number; type: string }
export type FoodSnapshot = { id: string; name: string; quantity: number; price: number }
export type Hold = { id: string; movie: Movie; show: Showtime; seats: string[]; seatDetails: SeatSnapshot[]; quantities: Record<string, number>; expiresAt: number; generation: number; consumed?: string }
export type Order = { id: string; hold: Hold; total: number; foodDetails: FoodSnapshot[]; status: OrderStatus; createdAt: number; checkAt: number; read: boolean; refundAt?: number }
export type Profile = { name: string; phone: string; birthday: string }
export type DemoState = { holds: Record<string, Hold>; orders: Order[]; profile: Profile; welcomeRead: boolean }
export interface DemoStorage { getItem(key: string): string | null; setItem(key: string, value: string): void; removeItem(key: string): void }
export const bookingStorageKey = 'cinema.demo.customer.v2'
export function createBookingStore(storage?: DemoStorage, clock = Date.now, scenario = 'ready') {
  let memory: DemoState = { holds: {}, orders: [], profile: { name: 'Khách demo', phone: '', birthday: '' }, welcomeRead: false }
  let memoryOnly = false
  const record = (value: unknown): value is Record<string, unknown> => !!value && typeof value === 'object' && !Array.isArray(value)
  function validHold(value: unknown): value is Hold {
    if (!record(value) || !record(value.movie) || !record(value.show) || !record(value.quantities)) return false
    return typeof value.id === 'string' && typeof value.movie.id === 'string' && typeof value.movie.title === 'string' && typeof value.movie.posterUrl === 'string' && typeof value.show.id === 'string' && value.show.movieId === value.movie.id && typeof value.show.room === 'string' && typeof value.show.format === 'string' && Number.isFinite(Date.parse(String(value.show.startAt))) && Number.isFinite(Date.parse(String(value.show.salesCloseAt))) && Number.isFinite(value.expiresAt) && Number.isInteger(value.generation) && Array.isArray(value.seats) && value.seats.length >= 1 && value.seats.length <= 8 && value.seats.every(id => typeof id === 'string' && seats.some(seat => seat.id === id)) && new Set(value.seats).size === value.seats.length && Object.entries(value.quantities).every(([id, count]) => { const product = products.find(p => p.id === id); return !!product && Number.isInteger(count) && Number(count) >= 0 && Number(count) <= product.max })
  }
  function load() {
    try {
      const raw = memoryOnly ? null : storage?.getItem(bookingStorageKey)
      if (raw) {
        const saved = JSON.parse(raw) as DemoState
        if (!record(saved.holds) || !Object.values(saved.holds).every(validHold) || !Array.isArray(saved.orders) || !saved.orders.every(order => record(order) && typeof order.id === 'string' && validHold(order.hold) && Number.isFinite(order.total) && order.total >= 0 && Number.isFinite(order.createdAt) && Number.isFinite(order.checkAt) && ['PENDING','CONFIRMED','FAILED','CANCELLED','EXPIRED','REFUND_PENDING','REFUNDED','REFUND_FAILED'].includes(order.status)) || !record(saved.profile) || !['name','phone','birthday'].every(key => typeof saved.profile[key as keyof Profile] === 'string')) throw new Error('Invalid demo state')
        // Keep older in-session demo snapshots usable during frontend upgrades.
        for (const hold of [...Object.values(saved.holds), ...saved.orders.map(order => order.hold)]) {
          if (!hold.seatDetails) hold.seatDetails = hold.seats.flatMap(id => { const seat = seats.find(s => s.id === id); return seat ? [{ id, label: seat.label, price: seat.price, type: seat.type }] : [] })
        }
        for (const order of saved.orders) if (!order.foodDetails) order.foodDetails = products.filter(p => order.hold.quantities[p.id]).map(p => ({ id: p.id, name: p.name, price: p.price, quantity: order.hold.quantities[p.id] }))
        memory = saved
      }
    } catch { memoryOnly = true /* Preserve unreadable storage unchanged; use the last usable memory snapshot. */ }
    return memory
  }
  function save(state: DemoState) { memory = state; try { if (!memoryOnly) storage?.setItem(bookingStorageKey, JSON.stringify(state)) } catch { memoryOnly = true } }
  function requireLive(hold: Hold | undefined) { if (!hold || hold.expiresAt <= clock() || hold.consumed) throw new Error('Giữ ghế đã hết hạn hoặc đã dùng. Vui lòng chọn lại ghế.'); return hold }
  function refresh() {
    const state = load()
    for (const order of state.orders) {
      if (order.status === 'PENDING' && order.hold.expiresAt <= clock()) order.status = 'EXPIRED'
      if (order.status === 'REFUND_PENDING' && (order.refundAt || Infinity) <= clock()) order.status = scenario === 'refund-failure' ? 'REFUND_FAILED' : 'REFUNDED'
    }
    save(state); return structuredClone(state)
  }
  return {
    snapshot: refresh,
    total(hold: Hold) { return hold.seats.reduce((sum, id) => sum + (seats.find(s => s.id === id)?.price || 0), 0) + products.reduce((sum, p) => sum + p.price * (hold.quantities[p.id] || 0), 0) },
    hold(movie: Movie, show: Showtime, ids: string[], generation?: number) {
      const state = load(), previous = state.holds[show.id]
      if (show.movieId !== movie.id || show.status !== 'AVAILABLE' || Date.parse(show.salesCloseAt) <= clock()) throw new Error('Suất đã đóng bán hoặc không khớp phim.')
      if (!ids.length || ids.length > 8 || new Set(ids).size !== ids.length) throw new Error('Vui lòng chọn từ 1 đến 8 ghế khác nhau.')
      if (generation !== undefined && previous?.generation !== generation) throw new Error('Lựa chọn đã thay đổi ở cửa sổ khác. Tải lại sơ đồ.')
      const sold = state.orders.filter(o => o.hold.show.id === show.id && ['CONFIRMED', 'PENDING'].includes(o.status)).flatMap(o => o.hold.seats)
      if (ids.some(id => seats.find(s => s.id === id)?.state !== 'FREE' || sold.includes(id)) || scenario === 'conflict' && ids.includes('1001')) throw new Error('Ghế vừa được người khác chọn trong mô phỏng. Chưa giữ ghế nào; vui lòng chọn lại.')
      const sameLive = previous && previous.expiresAt > clock() && !previous.consumed
      const hold: Hold = { id: sameLive ? previous.id : String(clock()), movie, show, seats: [...ids], seatDetails: ids.map(id => { const seat = seats.find(s => s.id === id)!; return { id, label: seat.label, price: seat.price, type: seat.type } }), quantities: sameLive ? previous.quantities : {}, expiresAt: sameLive ? previous.expiresAt : Math.min(clock() + (scenario === 'short-hold' ? 10000 : 300000), Date.parse(show.salesCloseAt)), generation: (previous?.generation || 0) + 1 }
      state.holds[show.id] = hold; save(state); return structuredClone(hold)
    },
    food(showId: string, quantities: Record<string, number>) {
      const state = load(), hold = requireLive(state.holds[showId])
      if (Object.entries(quantities).some(([id, count]) => { const product = products.find(p => p.id === id); return !product || !Number.isInteger(count) || count < 0 || count > product.max || !product.available && count > 0 })) throw new Error('Số lượng món chưa hợp lệ.')
      hold.quantities = { ...quantities }; save(state); return structuredClone(hold)
    },
    pay(showId: string, outcome: Outcome) {
      const state = load(), current = state.holds[showId]
      if (current?.consumed) { const order = state.orders.find(o => o.id === current.consumed); if (order) return structuredClone(order) }
      const hold = requireLive(current)
      const status: OrderStatus = outcome === 'success' ? 'CONFIRMED' : outcome === 'failure' ? 'FAILED' : outcome === 'cancel' ? 'CANCELLED' : outcome === 'expired' ? 'EXPIRED' : 'PENDING'
      const order: Order = { id: String(clock()) + String(state.orders.length), hold: structuredClone(hold), total: this.total(hold), foodDetails: products.filter(p => hold.quantities[p.id]).map(p => ({ id: p.id, name: p.name, price: p.price, quantity: hold.quantities[p.id] })), status, createdAt: clock(), checkAt: clock() + 2000, read: false }
      hold.consumed = order.id; state.orders.unshift(order); save(state); return structuredClone(order)
    },
    check(id: string) { const state = load(), order = state.orders.find(o => o.id === id); if (!order) throw new Error('Không tìm thấy đơn demo.'); if (order.status === 'PENDING') { if (order.hold.expiresAt <= clock()) order.status = 'EXPIRED'; else if (clock() >= order.checkAt) order.status = 'CONFIRMED' } save(state); return structuredClone(order) },
    cancel(id: string) { const state = load(), order = state.orders.find(o => o.id === id); if (!order) throw new Error('Không tìm thấy đơn.'); if (['REFUND_PENDING', 'REFUNDED'].includes(order.status)) return; if (order.status !== 'CONFIRMED' || Date.parse(order.hold.show.startAt) - clock() < 3600000) throw new Error('Chỉ hủy toàn đơn đã xác nhận khi còn ít nhất 60 phút.'); order.status = 'REFUND_PENDING'; order.refundAt = clock() + 2000; order.read = false; save(state) },
    profile(profile: Profile) { if (profile.name.trim().length < 2 || profile.name.length > 80 || !/^[\p{L}\p{M} '’-]+$/u.test(profile.name) || !/\p{L}/u.test(profile.name) || profile.phone && !/^0\d{9}$/.test(profile.phone) || profile.birthday && (!/^\d{4}-\d{2}-\d{2}$/.test(profile.birthday) || Number.isNaN(Date.parse(profile.birthday)) || new Date(profile.birthday).toISOString().slice(0, 10) !== profile.birthday || Date.parse(profile.birthday) > clock())) throw new Error('Kiểm tra tên, ngày sinh và số điện thoại 10 chữ số.'); const state = load(); state.profile = { ...profile, name: profile.name.trim() }; save(state) },
    read(id?: string) { const state = load(); if (!id || id === 'welcome') state.welcomeRead = true; state.orders.forEach(order => { if (!id || order.id === id) order.read = true }); save(state) },
    clear() { try { storage?.removeItem(bookingStorageKey) } catch { /* memory-only demo */ }; memory = { holds: {}, orders: [], profile: { name: 'Khách demo', phone: '', birthday: '' }, welcomeRead: false } },
  }
}

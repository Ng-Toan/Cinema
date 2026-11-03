import { catalogueSource } from '../movies/catalogueSource'
import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Armchair, Check, LockKeyhole, Minus, Plus, X } from 'lucide-react'
import { catalogueApi } from '../movies/catalogueApi'
import { dataSource } from '../../shared/data/config'
import { customerService } from './customerService'
import { CustomerFrame, QueryState } from './CustomerFrame'
import { money, showTime, useAction, useCustomer } from './customerHooks'
import { seatStateLabels } from './demoFixtures'
import type { Hold } from './bookingStore'
import type { Movie, Showtime } from '../movies/catalogueTypes'
import { useCinemaSession as useDemoSession } from '../auth/demoSession'

export default function BookingPage(){if(catalogueSource==='api')return <CustomerFrame title="Chưa có lịch chiếu"><p role="status">Đặt vé cho phim thật chưa được hỗ trợ.</p><Link to="/#films">Xem phim</Link></CustomerFrame>;return <DemoBookingPage/>}
function DemoBookingPage(){
 const [params] = useSearchParams(), session = useDemoSession(), query = useCustomer()
 const movieId = params.get('movieId') || '', showtimeId = params.get('showtimeId') || '', date = params.get('date') || ''
 const catalogue = useQuery({ queryKey: ['booking-show', dataSource, movieId], enabled: dataSource === 'mock' && !!session, queryFn: async ({ signal }) => ({ movie: await catalogueApi.detail(movieId, signal), days: await catalogueApi.schedule(movieId, signal) }), retry: false })
 const day = catalogue.data?.days.find(d => d.date === date), show = day?.showtimes.find(s => s.id === showtimeId && s.movieId === movieId)
 return <CustomerFrame title="Buổi phim của bạn" privatePage><QueryState query={query}>{catalogue.isPending ? <p role="status">Đang tải suất chiếu…</p> : catalogue.isError || !show || !catalogue.data ? <div className="surface" role="alert"><h2>Không tìm thấy lựa chọn phù hợp</h2><p>Phim, ngày hoặc suất trong đường dẫn không hợp lệ.</p><Link to={` /movies/${movieId}`.trim()}>Chọn lại suất</Link></div> : <BookingFlow key={show.id} movie={catalogue.data.movie} show={show}/>}</QueryState></CustomerFrame>
}
function BookingFlow({ movie, show }: { movie: Movie; show: Showtime }) {
 const query = useCustomer(), [params, setParams] = useSearchParams(), navigate = useNavigate(), action = useAction()
 const heading = useRef<HTMLHeadingElement>(null)
 const step = params.get('step') || 'seats', [chosen, setChosen] = useState<string[]>(() => { const h = customerService.snapshot().holds[show.id]; return h && h.expiresAt > Date.now() && !h.consumed ? h.seats : [] })
 const [now, setNow] = useState(Date.now), [zoom, setZoom] = useState(1)
 const state = query.data, hold = state?.holds[show.id], live = hold && hold.expiresAt > now && !hold.consumed
 const [quantities, setQuantities] = useState<Record<string, number>>(() => hold && hold.expiresAt > Date.now() && !hold.consumed ? hold.quantities : {})
 useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer) }, [])
 useEffect(() => { heading.current?.focus() }, [step])
 function go(next: string) { const p = new URLSearchParams(params); p.set('step', next); setParams(p) }
 const sold = (state?.orders || []).filter(o => o.hold.show.id === show.id && ['CONFIRMED', 'PENDING'].includes(o.status)).flatMap(o => o.hold.seats)
 const expired = hold && hold.expiresAt <= now
 const displayed: Hold = { id: '', movie, show, seats: chosen, seatDetails: query.data?.seats.filter(s => chosen.includes(s.id)) || [], quantities, expiresAt: 0, generation: 0 }
 const total = customerService.total(displayed)
 async function next() { await action.run(async () => {
  if (!['seats', 'food', 'payment'].includes(step)) throw new Error('Bước đặt vé không hợp lệ.');
  if (step === 'seats') { await customerService.hold(movie, show, chosen, hold?.generation); go('food') }
  else if (step === 'food') { await customerService.food(show.id, quantities); go('payment') }
  else { await customerService.food(show.id, quantities); const order = await customerService.pay(show.id); navigate(`/payment/${order.id}`) }
  await query.refetch()
 }) }
 return <><ol className="booking-progress" aria-label="Tiến trình đặt vé">{[['seats', 'Ghế'], ['food', 'Bắp nước'], ['payment', 'Thanh toán']].map(([value, label], i) => <li key={value} aria-current={step === value ? 'step' : undefined}><span>{i + 1}</span>{label}</li>)}</ol>
 <div className="booking-grid"><section className="surface booking-content">
 {show.status !== 'AVAILABLE' || Date.parse(show.salesCloseAt) <= now ? <div role="alert"><h2>Suất đã đóng bán</h2><Link to={`/movies/${movie.id}#showtimes`}>Chọn suất khác</Link></div> : step !== 'seats' && !live ? <div role="alert"><h2>Giữ ghế không còn hiệu lực</h2><p>Chưa thể tiếp tục bằng lựa chọn cũ. Không có vé hoặc thanh toán thật.</p>{hold?.consumed && <Link to={`/orders/${hold.consumed}`}>Xem đơn demo đã tạo</Link>}<button onClick={() => { setChosen([]); go('seats') }}>Chọn lại ghế</button></div> : step === 'seats' ? <>
 <p className="eyebrow">01 / CHỌN VỊ TRÍ</p><h2 ref={heading} tabIndex={-1}>Khoảng riêng của bạn.</h2><p>Chọn 1–8 ghế thường · Giá minh họa {money(query.data?.seats[0]?.price || 0)}/ghế.</p>{expired && <p role="alert" className="inline-alert">Giữ ghế trước đã hết hạn. Chọn và xác nhận lại để tạo lượt giữ demo mới.</p>}
 <div className="seat-tools"><span>Cuộn ngang trong sơ đồ trên mobile.</span><button aria-label="Thu nhỏ sơ đồ" disabled={zoom <= 1} onClick={() => setZoom(1)}><Minus size={16}/></button><button aria-label="Phóng to sơ đồ" disabled={zoom >= 1.4} onClick={() => setZoom(1.4)}><Plus size={16}/></button></div>
 <div className="seat-pan" tabIndex={0} aria-label="Sơ đồ ghế, dùng Tab và Enter hoặc phím cách"><div className="seat-map" style={{ width: `${Math.round(480 * zoom)}px` }}><div className="screen-label">MÀN HÌNH</div><div className="seat-rows">{Array.from(new Set(query.data?.seats.map(seat => seat.row))).map(row => <div className="seat-row" key={row}><strong>{row}</strong>{query.data?.seats.filter(s => s.row === row).map(seat => { const status = sold.includes(seat.id) ? 'SOLD' : chosen.includes(seat.id) ? 'SELECTED' : seat.state; return <button key={seat.id} className={`seat seat-${status.toLowerCase()}`} disabled={!['FREE', 'SELECTED'].includes(status)} aria-label={`${seat.label}, ${seat.type}, ${seatStateLabels[status]}`} aria-pressed={status === 'SELECTED'} onClick={() => { if (chosen.includes(seat.id)) setChosen(chosen.filter(id => id !== seat.id)); else if (chosen.length < 8) setChosen([...chosen, seat.id]); else action.setMessage('Tối đa 8 ghế trong một lượt giữ demo.') }}><Armchair size={18}/><span>{seat.number}</span>{status === 'SELECTED' ? <Check size={10}/> : status === 'SOLD' || status === 'DISABLED' ? <X size={10}/> : status === 'HELD' ? <LockKeyhole size={10}/> : null}</button> })}<strong>{row}</strong></div>)}</div></div></div>
 <ul className="seat-legend">{Object.entries(seatStateLabels).map(([value, label]) => <li key={value}><Armchair size={16} className={`legend-${value.toLowerCase()}`}/>{label}</li>)}</ul><p className="hint">Giữ ghế mô phỏng tối đa 5 phút, kết thúc trước giờ chiếu 15 phút. Đổi ghế hoặc tải lại không gia hạn lượt giữ đang còn hiệu lực.</p>
 </> : step === 'food' ? <><p className="eyebrow">02 / THÊM MỘT CHÚT VUI</p><h2 ref={heading} tabIndex={-1}>Phim hay, bắp thơm.</h2><p>Không bắt buộc · Bạn có thể bỏ qua bước này.</p><div className="product-list">{query.data?.products.map(product => <article className="product-card" key={product.id}><img src={product.image} alt={product.name}/><div><h3>{product.name}</h3><p>{product.description}</p><strong>{money(product.price)}</strong><p className="hint">{product.available ? `Tối đa ${product.max} phần` : 'Tạm hết bán'}</p></div><div className="quantity"><button aria-label={`Giảm ${product.name}`} disabled={!quantities[product.id]} onClick={() => setQuantities({ ...quantities, [product.id]: (quantities[product.id] || 0) - 1 })}><Minus size={16}/></button><output aria-label={`Số lượng ${product.name}`}>{quantities[product.id] || 0}</output><button aria-label={`Thêm ${product.name}`} disabled={!product.available || (quantities[product.id] || 0) >= product.max} onClick={() => setQuantities({ ...quantities, [product.id]: (quantities[product.id] || 0) + 1 })}><Plus size={16}/></button></div></article>)}</div><button className="text-action" disabled={action.busy} onClick={() => void action.run(async () => { await customerService.food(show.id, {}); setQuantities({}); go('payment'); await query.refetch() })}>Bỏ qua bắp nước</button></> : step === 'payment' ? <><p className="eyebrow">03 / KIỂM TRA LẦN CUỐI</p><h2 ref={heading} tabIndex={-1}>Sẵn sàng cho buổi phim?</h2><p>Kiểm tra phim, suất, ghế và các món trong phần tóm tắt.</p><div className="payment-method"><strong>VNPay · Thanh toán demo</strong><p>Không chuyển cổng thanh toán, không thu thông tin thẻ và không thu tiền.</p></div><p className="hint">Đơn và vé chỉ để minh họa. Bạn sẽ thấy kết quả mô phỏng ở bước tiếp theo; không dùng làm bằng chứng thanh toán thật.</p></> : <><h2>Bước không hợp lệ</h2><button onClick={() => go('seats')}>Về chọn ghế</button></>}
 {action.message && <p role="alert" className="inline-alert">{action.message}</p>}
 </section><aside className="surface booking-summary"><p className="eyebrow">TÓM TẮT BUỔI HẸN</p><div className="summary-film"><img src={movie.posterUrl} alt=""/><div><h2>{movie.title}</h2><p>{showTime(show.startAt)}<br/>{show.room} · {show.format}</p></div></div><dl><div><dt>Ghế thường</dt><dd>{chosen.map(id => query.data?.seats.find(s => s.id === id)?.label).join(', ') || 'Chưa chọn'}</dd></div>{query.data?.products.filter(p => quantities[p.id]).map(p => <div key={p.id}><dt>{p.name} × {quantities[p.id]}</dt><dd>{money(p.price * quantities[p.id])}</dd></div>)}<div className="summary-total"><dt>Tổng demo</dt><dd>{money(total)}</dd></div></dl>{live && <p role="timer" aria-label="Thời gian giữ ghế còn lại" className="hold-timer">Giữ ghế còn {Math.floor(Math.ceil((hold.expiresAt - now) / 1000) / 60)}:{String(Math.ceil((hold.expiresAt - now) / 1000) % 60).padStart(2, '0')}</p>}
 <div className="booking-continue"><span>{money(total)}</span><button className="primary" disabled={action.busy || !['seats', 'food', 'payment'].includes(step) || step === 'seats' && !chosen.length || step !== 'seats' && !live || Date.parse(show.salesCloseAt) <= now} onClick={() => void next()}>{action.busy ? 'Đang xử lý…' : step === 'payment' ? 'Thanh toán demo' : 'Tiếp tục'}</button></div>{step !== 'seats' && <button className="summary-back" onClick={() => go(step === 'payment' ? 'food' : 'seats')}>Quay lại sửa {step === 'payment' ? 'bắp nước' : 'ghế'}</button>}<Link to={`/movies/${movie.id}#showtimes`}>Đổi suất chiếu</Link></aside></div></>
}

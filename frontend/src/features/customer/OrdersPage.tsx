import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import QRCode from 'qrcode'
import { CheckCircle2, Clock3, CircleAlert } from 'lucide-react'
import { catalogueSource } from '../movies/catalogueSource'
import ApiOrdersPage from './ApiOrdersPage'
import { CustomerFrame, QueryState } from './CustomerFrame'
import { money, showTime, useAction, useCustomer } from './customerHooks'
import { customerService } from './customerService'
import { orderLabels } from './demoFixtures'
import { Dialog } from '../../shared/ui/Dialog'
import type { Order } from './bookingStore'

export default function OrdersPage() {
 return catalogueSource === 'api' ? <ApiOrdersPage /> : <DemoOrdersPage />
}

function DemoOrdersPage() {
 const { orderId } = useParams(), location = useLocation(), query = useCustomer(), action = useAction()
 const [filter, setFilter] = useState('ALL'), [page, setPage] = useState(1), [confirm, setConfirm] = useState(false), [qr, setQr] = useState(false)
 const [now, setNow] = useState(Date.now)
 useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer) }, [])
 const { refetch } = query
 const result = location.pathname.startsWith('/payment/'), order = query.data?.orders.find(o => o.id === orderId)
 const orders = query.data?.orders.filter(o => filter === 'ALL' || o.status === filter) || [], pages = Math.max(1, Math.ceil(orders.length / 4))
 useEffect(() => { if (order?.status !== 'REFUND_PENDING') return; const timer = setInterval(() => void refetch(), 1000); return () => clearInterval(timer) }, [order?.status, refetch])
 async function check() { await action.run(async () => { if (orderId) await customerService.check(orderId); await query.refetch() }) }
 return <CustomerFrame title={result ? 'Kết quả thanh toán demo' : orderId ? 'Chi tiết đơn của bạn' : 'Những buổi phim của bạn'} privatePage><QueryState query={query}>{orderId ? !order ? <section className="surface"><h2>Không tìm thấy đơn demo</h2><p>Đơn không có trong phiên này hoặc dữ liệu demo đã được xóa khi đăng xuất.</p><Link to="/orders">Về đơn của tôi</Link></section> : <>
 <div className={`surface result-panel result-${order.status.toLowerCase()}`}>{order.status === 'CONFIRMED' ? <CheckCircle2 size={40}/> : order.status === 'PENDING' || order.status === 'REFUND_PENDING' ? <Clock3 size={40}/> : <CircleAlert size={40}/>}<p className="eyebrow">ĐƠN DEMO #{order.id}</p><h2>{orderLabels[order.status]}</h2><p>{order.status === 'CONFIRMED' ? 'Buổi phim đã được xác nhận trong mô phỏng. Không có tiền thật được thu.' : order.status === 'PENDING' ? 'Đang chờ xác nhận demo. Chưa có vé; kiểm tra lại để nhận trạng thái mới.' : order.status === 'FAILED' ? 'Mô phỏng thanh toán thất bại. Thông tin lựa chọn của bạn vẫn ở bên dưới.' : order.status.startsWith('REFUND') ? 'Mô phỏng hủy toàn đơn và hoàn cả vé lẫn bắp nước; không có hoàn tiền thật.' : 'Đơn không còn hiệu lực. Bạn có thể bắt đầu lượt đặt demo mới.'}</p>{order.status === 'PENDING' && <button className="primary" disabled={action.busy} onClick={() => void check()}>Kiểm tra lại trạng thái</button>}{result && <Link to={`/orders/${order.id}`}>Xem chi tiết đơn</Link>}</div>
 <div className="order-detail-grid"><section className="surface"><OrderSummary order={order}/><h3>Bắp nước</h3>{Object.values(order.hold.quantities).some(Boolean) ? order.foodDetails.map(p => <p key={p.id}>{p.name} × {p.quantity} · {money(p.price * p.quantity)}</p>) : <p>Không kèm bắp nước.</p>}<p>Ngày tạo: {showTime(new Date(order.createdAt).toISOString())}</p><p className="hint">Nguồn: phiên demo trên trình duyệt · Không phải đơn có giá trị sử dụng.</p></section><aside className="surface"><p className="eyebrow">VÉ CỦA BẠN</p>{order.status === 'CONFIRMED' ? <><h2>Hẹn bạn tại màn ảnh.</h2><button className="primary" onClick={() => setQr(true)}>Mở vé QR minh họa</button><p className="hint">Vé minh họa — không có giá trị sử dụng</p></> : <><h2>Chưa có vé hiệu lực</h2><p>Vé chỉ hiển thị khi đơn demo được xác nhận.</p></>}
 {order.status === 'CONFIRMED' && Date.parse(order.hold.show.startAt) - now >= 3600000 && <button className="cancel-order" onClick={() => setConfirm(true)}>Hủy toàn đơn demo</button>}<p className="hint">Theo quy tắc dự án: chỉ hủy toàn đơn đã xác nhận khi còn ít nhất 60 phút; hoàn cả vé và món. Đây là mô phỏng, không phải điều khoản thương mại.</p><Link to={`/movies/${order.hold.movie.id}#showtimes`}>Đặt lượt demo mới</Link></aside></div>
 {confirm && <Dialog title="Hủy toàn đơn demo?" onClose={() => setConfirm(false)}><p>Hủy toàn bộ ghế và bắp nước. Số tiền hoàn mô phỏng: {money(order.total)}.</p><button disabled={action.busy} onClick={() => setConfirm(false)}>Giữ lại đơn</button><button className="primary" disabled={action.busy} onClick={() => void action.run(async () => { await customerService.cancel(order.id); await query.refetch(); setConfirm(false) })}>Xác nhận hủy demo</button>{action.message && <p role="alert">{action.message}</p>}</Dialog>}
 {qr && order.status === 'CONFIRMED' && <Dialog title="Vé minh họa — không có giá trị sử dụng" onClose={() => setQr(false)}><Ticket order={order}/></Dialog>}
 </> : <><div className="orders-toolbar"><label>Lọc đơn <select value={filter} onChange={e => { setFilter(e.target.value); setPage(1) }}><option value="ALL">Tất cả trạng thái</option>{Object.entries(orderLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label><Link className="button-primary" to="/#films">Chọn buổi phim mới</Link></div>{!orders.length ? <section className="surface empty-state"><h2>Chưa có đơn phù hợp</h2><p>Những buổi phim demo của bạn sẽ xuất hiện tại đây.</p><Link to="/#films">Khám phá phim</Link></section> : <div className="order-list">{orders.slice((page - 1) * 4, page * 4).map(item => <Link className="surface order-card" key={item.id} to={`/orders/${item.id}`}><img src={item.hold.movie.posterUrl} alt=""/><div><span className="status-chip">{orderLabels[item.status]}</span><h2>{item.hold.movie.title}</h2><p>{showTime(item.hold.show.startAt)} · {item.hold.show.room}</p><p>Đơn demo #{item.id}</p></div><strong>{money(item.total)}</strong></Link>)}</div>}<nav className="pagination" aria-label="Phân trang đơn"><button disabled={page <= 1} onClick={() => setPage(page - 1)}>Trước</button><span>Trang {page}/{pages}</span><button disabled={page >= pages} onClick={() => setPage(page + 1)}>Sau</button></nav></>}{action.message && <p role="alert">{action.message}</p>}</QueryState></CustomerFrame>
}
function OrderSummary({ order }: { order: Order }) { return <><div className="summary-film"><img src={order.hold.movie.posterUrl} alt=""/><div><h2>{order.hold.movie.title}</h2><p>{showTime(order.hold.show.startAt)}<br/>{order.hold.show.room} · {order.hold.show.format}</p></div></div><p>Ghế: {order.hold.seatDetails.map(seat => seat.label).join(', ')}</p><p className="total-price">Tổng demo: {money(order.total)}</p></> }
function Ticket({ order }: { order: Order }) {
 const canvas = useRef<HTMLCanvasElement>(null), [error, setError] = useState(false)
 useEffect(() => { if (canvas.current) void QRCode.toCanvas(canvas.current, JSON.stringify({ demo: true, usable: false, orderId: order.id }), { width: 220, margin: 4 }).catch(() => setError(true)) }, [order.id])
 return <div className="demo-ticket"><OrderSummary order={order}/>{error ? <p role="alert">Không tạo được QR minh họa.</p> : <canvas ref={canvas} role="img" aria-label={`QR demo của đơn ${order.id}, không có giá trị sử dụng`}/>}<strong>Vé minh họa — không có giá trị sử dụng</strong><p>Mã demo: {order.id}<br/>Không dùng để vào rạp.</p></div>
}

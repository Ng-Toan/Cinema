import { type ReactNode } from 'react'
import { useCustomer } from './customerHooks'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { Bell, LogOut } from 'lucide-react'
import { customerService } from './customerService'
import { setDemoSession, useDemoSession } from '../auth/demoSession'
import { dataSource } from '../../shared/data/config'


export function CustomerFrame({ title, eyebrow = 'CINEMA / DÀNH CHO BẠN', children, privatePage = false }: { title: string; eyebrow?: string; children: ReactNode; privatePage?: boolean }) {
 const session = useDemoSession(), location = useLocation(), navigate = useNavigate(), query = useCustomer()
 const unread = query.data ? query.data.orders.filter(o => !o.read).length + Number(!query.data.welcomeRead) : 0
 return <div className="customer-app"><a className="skip-link" href="#customer-main">Đến nội dung</a><header className="utility-header"><Link className="brand" to="/">CINEMA.</Link><nav aria-label="Điều hướng khách hàng"><Link to="/#films">Phim</Link><Link to="/news">Tin tức</Link><Link to="/info/about">Về rạp</Link><Link to="/orders">Đơn của tôi</Link><Link to="/notifications" aria-label={`Thông báo, ${session ? unread : 0} chưa đọc`}><Bell size={18}/>{session ? unread : 0}</Link><Link to={session ? '/account' : '/login'}>{session ? 'Tài khoản' : 'Đăng nhập'}</Link>{session && <button aria-label="Đăng xuất demo" onClick={() => { customerService.clear(); setDemoSession(false); void query.refetch(); navigate('/') }}><LogOut size={18}/></button>}</nav></header><main id="customer-main" className="customer-main"><div className="page-heading"><p className="eyebrow">{eyebrow}</p><h1>{title}</h1><p className="demo-caption">Demo giao diện · Không giữ ghế, thu tiền hay cấp vé thật.</p></div>{dataSource !== 'mock' ? <div role="status" className="surface"><h2>Chức năng chưa được nối API</h2><p>Adapter khách hàng chưa hỗ trợ nguồn API. Không gửi yêu cầu tài chính hoặc tài khoản.</p></div> : privatePage && !session ? <section className="surface"><h2>Tiếp tục với phiên demo</h2><p>Đăng nhập demo để xem đơn và thao tác đặt vé minh họa.</p><Link className="button-primary" to={`/login?returnTo=${encodeURIComponent(location.pathname + location.search)}`} state={{ backgroundLocation: location }}>Đăng nhập demo để tiếp tục</Link></section> : children}</main><footer className="customer-footer"><Link className="brand" to="/">CINEMA.</Link><nav><Link to="/info/contact">Liên hệ</Link><Link to="/info/guide">Hướng dẫn</Link><Link to="/info/policies">Chính sách</Link><Link to="/news">Tin tức</Link></nav><p>Thông tin trình diễn · Chưa công bố địa chỉ/hotline chính thức.</p></footer></div>
}
export function QueryState({ query, children }: { query: ReturnType<typeof useCustomer>; children: ReactNode }) {
 return query.isPending ? <div className="surface" role="status">Đang tải trải nghiệm của bạn…</div> : query.isError ? <div className="surface" role="alert"><h2>Chưa thể tải dữ liệu</h2><p>{query.error.message}</p><button onClick={() => void query.refetch()}>Thử lại</button></div> : <>{children}</>
}

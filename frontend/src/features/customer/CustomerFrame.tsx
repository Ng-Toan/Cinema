import { realAuth, useAuth } from '../auth/realSession'
import { type ReactNode } from 'react'
import { useCustomer } from './customerHooks'
import { Link, useLocation } from 'react-router-dom'


import { useDemoSession } from '../auth/demoSession'
import { dataSource } from '../../shared/data/config'
import { SiteHeader } from '../../shared/navigation/SiteHeader'
import { SiteFooter } from '../../shared/navigation/SiteFooter'


export function CustomerFrame({ title, eyebrow = 'CINEMA / DÀNH CHO BẠN', children, privatePage = false }: { title: string; eyebrow?: string; children: ReactNode; privatePage?: boolean }) {
 const demo = useDemoSession(), auth = useAuth(), session = realAuth ? auth.user : demo, location = useLocation()
 return <div className="customer-app"><a className="skip-link" href="#customer-main">Đến nội dung</a><SiteHeader /><main id="customer-main" className="customer-main"><div className="page-heading"><p className="eyebrow">{eyebrow}</p><h1>{title}</h1><p className="demo-caption">Demo giao diện · Không giữ ghế, thu tiền hay cấp vé thật.</p></div>{dataSource !== 'mock' ? <div role="status" className="surface"><h2>Chức năng chưa được nối API</h2><p>Adapter khách hàng chưa hỗ trợ nguồn API. Không gửi yêu cầu tài chính hoặc tài khoản.</p></div> : privatePage && !session ? <section className="surface"><h2>Tiếp tục với phiên demo</h2><p>Đăng nhập demo để xem đơn và thao tác đặt vé minh họa.</p><Link className="button-primary" to={`/login?returnTo=${encodeURIComponent(location.pathname + location.search)}`} state={{ backgroundLocation: location }}>Đăng nhập demo để tiếp tục</Link></section> : children}</main><SiteFooter /></div>
}
export function QueryState({ query, children }: { query: ReturnType<typeof useCustomer>; children: ReactNode }) {
 return query.isPending ? <div className="surface" role="status">Đang tải trải nghiệm của bạn…</div> : query.isError ? <div className="surface" role="alert"><h2>Chưa thể tải dữ liệu</h2><p>{query.error.message}</p><button onClick={() => void query.refetch()}>Thử lại</button></div> : <>{children}</>
}

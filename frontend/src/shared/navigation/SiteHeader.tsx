import { NotificationBell } from '../../features/notifications/NotificationInbox'
import { catalogueSource } from '../../features/movies/catalogueSource'
import { useHomepageHeader } from './useHomepageHeader'
import { realAuth, useAuth, logoutSession } from '../../features/auth/realSession'
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { Bell, LogOut } from 'lucide-react'
import { Avatar } from '../ui/Avatar'
import { useQueryClient } from '@tanstack/react-query'
import { customerNavigation } from './customerNavigation'
import { dataSource } from '../data/config'
import { useDemoSession, setDemoSession } from '../../features/auth/demoSession'
import { useCustomer } from '../../features/customer/customerHooks'
import { customerService } from '../../features/customer/customerService'
import './site-header.css'

export function SiteHeader({ homepage = false }: { homepage?: boolean }) {
  const auth = useAuth(), demo = useDemoSession()
  const session = realAuth ? (auth.user ? { displayName: auth.user.fullName } : null) : demo
  const customer = useCustomer(!!session), cache = useQueryClient()
  const location = useLocation(), navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLElement>(null), menu = useRef<HTMLButtonElement>(null)
  const closeMenu = useCallback(() => setOpen(false), [])
  useHomepageHeader(root, homepage, closeMenu)
  // Keep the scroll hook's classes when React changes menu state.
  useLayoutEffect(() => { root.current?.classList.toggle('menu-open', open) }, [open, homepage])
  const name = (realAuth ? auth.user?.fullName : customer.data?.profile.name) || session?.displayName || 'Khách demo'
  const unread = customer.data ? customer.data.orders.filter(order => !order.read).length + Number(!customer.data.welcomeRead) : 0
  useEffect(() => {
    if (!open) return
    function outside(event: PointerEvent) { if (!root.current?.contains(event.target as Node)) setOpen(false) }
    function escape(event: KeyboardEvent) { if (event.key === 'Escape') { setOpen(false); menu.current?.focus() } }
    document.addEventListener('pointerdown', outside); document.addEventListener('keydown', escape)
    return () => { document.removeEventListener('pointerdown', outside); document.removeEventListener('keydown', escape) }
  }, [homepage, open])
  function logout() {
    if (realAuth) void logoutSession().catch(() => { /* AuthStatus displays retry */ })
    customerService.clear(); setDemoSession(false)
    cache.removeQueries({ queryKey: ['customer', dataSource] })
    setOpen(false); navigate('/')
  }
  const brand = <span className="logo-badge"><img src="/brand/cinema-logo-full.png" alt="CINEMA — Theaters & Entertainment" width={64} height={61} decoding="async" /></span>
  return <header ref={root} className={`cinema-site-header ${homepage ? 'site-header--home' : 'site-header--solid'}`} onClick={event => { if ((event.target as HTMLElement).closest('a')) setOpen(false) }}>
    {homepage ? <a className="logo" href="#" aria-label="CINEMA.">{brand}</a> : <Link className="logo" to="/" aria-label="CINEMA.">{brand}</Link>}
    <nav aria-label="Điều hướng chính">{customerNavigation.map(item => <Link key={item.to} to={item.to}>{item.label}</Link>)}</nav>
    <div className="header-actions">
      {dataSource === 'mock' && catalogueSource === 'mock' && <span className="home-demo-label" title={realAuth ? "Dữ liệu phim/đặt vé demo. Tài khoản dùng API thật." : "Phim và tài khoản mô phỏng. Đăng ký dùng API thật."}>Bản demo</span>}
      {session ? <>
        {realAuth ? <NotificationBell /> : <Link className="header-icon" to="/notifications" aria-label={`Thông báo, ${unread} chưa đọc`}><Bell size={18} aria-hidden="true" />{unread > 0 && <span className="header-unread" aria-hidden="true">{unread > 99 ? '99+' : unread}</span>}</Link>}
        <Link className="header-account" to="/account" aria-label={`Tài khoản của ${name}`} title={name}><Avatar className="header-avatar" url={realAuth?auth.user?.avatarUrl:null}/><span className="header-name">{name}</span></Link>
        <button className="header-icon header-logout" type="button" aria-label={realAuth ? "Đăng xuất" : "Đăng xuất demo"} title="Đăng xuất" onClick={logout}><LogOut size={18} aria-hidden="true" /></button>
      </> : homepage ? <button className="small" data-auth="true" onClick={() => navigate(`/login?returnTo=${encodeURIComponent(location.pathname + location.search + location.hash)}`, { state: { backgroundLocation: location } })}>Đăng nhập ↗</button> : <Link className="small" to={`/login?returnTo=${encodeURIComponent(location.pathname + location.search + location.hash)}`} state={{ backgroundLocation: location }}>Đăng nhập ↗</Link>}
      <button ref={menu} className="header-menu" type="button" aria-label="Mở menu điều hướng" aria-expanded={open} aria-controls="headerDropdown" onClick={() => { root.current?.classList.remove('is-hidden'); setOpen(value => !value) }}><span>Menu</span><i aria-hidden="true" /></button>
    </div>
    <nav className="header-dropdown" id="headerDropdown" aria-label="Menu thu gọn" inert={!open}>{customerNavigation.map(item => <Link key={item.to} to={item.to}>{item.label} <span aria-hidden="true">↗</span></Link>)}</nav>
  </header>
}

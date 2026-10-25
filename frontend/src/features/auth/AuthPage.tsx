import { lazy, Suspense, useEffect, useRef } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
const RegisterPage = lazy(() => import('../registration/RegisterPage').then(module => ({ default: module.RegisterPage })))
import { DemoAuthForm } from './DemoAuthForm'
import { safeReturnTo } from './returnTo'
import { SiteFooter } from '../../shared/navigation/SiteFooter'

export default function AuthPage({ modal = false }: { modal?: boolean }) {
  const location = useLocation(), navigate = useNavigate()
  const dialog = useRef<HTMLDialogElement>(null)
  const requested = new URLSearchParams(location.search).get('returnTo')
  const returnTo = safeReturnTo(requested)
  const mode = location.pathname.slice(1)
  const suffix = returnTo === '/' ? '' : `?returnTo=${encodeURIComponent(returnTo)}`
  useEffect(() => {
    if (!modal) return
    const opener = document.activeElement as HTMLElement | null
    const node = dialog.current
    node?.showModal()
    window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: true }))
    return () => { node?.close(); window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: false })); if (opener?.isConnected) opener.focus({ preventScroll: true }) }
  }, [modal])
  const content = <>
    <div className="auth-top"><Link to={returnTo} className="brand">CINEMA.</Link>{modal && <button onClick={() => navigate(-1)} aria-label="Đóng tài khoản">×</button>}</div>
    <div className="auth-layout"><aside className="auth-art"><img width="640" height="640" src="/homepage/assets/cinema-movie-time.jpg" alt="Bắp nước và điện ảnh Cinema" /><p>Một tấm vé.<br />Ngàn điều đáng nhớ.</p></aside>
      <div className="auth-content">
        <nav className="auth-tabs" aria-label="Tài khoản"><Link to={'/login' + suffix} replace state={location.state} aria-current={mode === 'login' ? 'page' : undefined}>Đăng nhập</Link><Link to={'/register' + suffix} replace state={location.state} aria-current={mode === 'register' ? 'page' : undefined}>Đăng ký</Link></nav>
        {mode === 'register' ? <><p className="auth-live-label">Đăng ký và OTP dùng hệ thống thật. Thao tác gửi mã sẽ gửi email thật.</p><Suspense fallback={<p role="status">Đang mở form đăng ký…</p>}><RegisterPage /></Suspense></> : <DemoAuthForm key={mode} mode={mode} returnTo={returnTo} suffix={suffix} />}
      </div>
    </div>
  </>
  return modal ? <dialog ref={dialog} className="auth-dialog" aria-label="Tài khoản Cinema" onCancel={() => navigate(-1)}>{content}</dialog> : <><div className="auth-page">{content}</div><SiteFooter /></>
}

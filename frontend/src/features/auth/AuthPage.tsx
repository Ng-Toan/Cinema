import { realAuth } from './realSession'
import { PasswordResetForm } from './PasswordResetForm'
import { useGoogleReturn } from './useGoogleReturn'
import { lazy, Suspense, useContext, useEffect, useRef, useState } from 'react'
import { GoogleReturnContext } from './googleReturnContext'
import { Link, useLocation, useNavigate } from 'react-router-dom'
const RegisterPage = lazy(() => import('../registration/RegisterPage').then(module => ({ default: module.RegisterPage })))
import { DemoAuthForm } from './DemoAuthForm'
import { safeReturnTo } from './returnTo'

export default function AuthPage({ modal = false }: { modal?: boolean }) {
  const location = useLocation(), navigate = useNavigate()
  const dialog = useRef<HTMLDialogElement>(null)
  const requested = new URLSearchParams(location.search).get('returnTo')
  const returnTo = safeReturnTo(requested)
  const mode = location.pathname.slice(1)
  const coordinatedGoogle = useContext(GoogleReturnContext)
  const ownGoogle = useGoogleReturn(!coordinatedGoogle && !modal && mode === 'login')
  const google = coordinatedGoogle ?? ownGoogle
  const [googleName, setGoogleName] = useState('')
  const suffix = returnTo === '/' ? '' : `?returnTo=${encodeURIComponent(returnTo)}`
  useEffect(() => {
    if (!modal) return
    const opener = document.activeElement as HTMLElement | null
    const node = dialog.current
    node?.showModal()
    window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: true }))
    return () => { node?.close(); window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: false })); if (opener?.isConnected) opener.focus({ preventScroll: true }) }
  }, [modal])
  if (google.pending) return null
  const content = <>
    {modal && <div className="auth-top"><Link to={returnTo} className="brand">CINEMA.</Link>{modal && <button onClick={() => navigate(-1)} aria-label="Đóng tài khoản">×</button>}</div>}
    <div className="auth-layout"><aside className="auth-art"><img width="640" height="640" src="/homepage/assets/cinema-movie-time.jpg" alt="Bắp nước và điện ảnh Cinema" /><p>Một tấm vé.<br />Ngàn điều đáng nhớ.</p></aside>
      <div className="auth-content">
        <nav className="auth-tabs" aria-label="Tài khoản"><Link to={'/login' + suffix} replace state={location.state} aria-current={mode === 'login' ? 'page' : undefined}>Đăng nhập</Link><Link to={'/register' + suffix} replace state={location.state} aria-current={mode === 'register' ? 'page' : undefined}>Đăng ký</Link></nav>
        {mode === 'login' && google.message && <p className="field-error" role="alert">{google.message}</p>}
        {mode === 'login' && google.retryable && <button type="button" onClick={() => void google.finish()}>Thử lại Google</button>}
        {mode === 'login' && google.needsName ? <div className="auth-form"><h1>Hoàn tất tài khoản</h1><form onSubmit={event => { event.preventDefault(); void google.finish(googleName) }}><label htmlFor="google-name">Họ và tên</label><input id="google-name" required maxLength={100} value={googleName} onChange={event => setGoogleName(event.target.value)} /><button type="submit" className="primary">Hoàn tất đăng nhập</button><button type="button" onClick={() => void google.dismiss()}>Dùng email và mật khẩu</button></form></div> : (mode === 'register' ? <><p className="auth-live-label">Đăng ký và OTP dùng hệ thống thật. Thao tác gửi mã sẽ gửi email thật.</p><Suspense fallback={<p role="status">Đang mở form đăng ký…</p>}><RegisterPage /></Suspense></> : realAuth && (mode === 'forgot-password' || mode === 'reset-password') ? <PasswordResetForm /> : <DemoAuthForm key={mode} mode={mode} returnTo={returnTo} suffix={suffix} />)}
      </div>
    </div>
  </>
  return modal ? <dialog ref={dialog} className="auth-dialog" aria-label="Tài khoản Cinema" onCancel={() => navigate(-1)}>{content}</dialog> : <><main className="auth-page">{content}</main></>
}

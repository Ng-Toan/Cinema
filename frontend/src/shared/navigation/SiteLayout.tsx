import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { SiteHeader } from './SiteHeader'
import { SiteFooter } from './SiteFooter'
import { CinemaChatWidget } from '../../features/chat/CinemaChatWidget'
import './site-layout.css'
import { googleReturnOutcome, realAuth, refreshSession, useAuth } from '../../features/auth/realSession'

// Routes supplies the displayed background location while an auth dialog is open.
export function SiteLayout() {
  const path = useLocation().pathname
  const homepage = path === '/'
  const publicInformation = path.startsWith('/info/')
  const auth = useAuth()
  // Resolve the live role before mounting any customer page or its data hooks.
  // The shared Google return must mount once to finish restoring the identity.
  const googleReturn = path === '/login' && googleReturnOutcome() !== null
  if (realAuth && auth.status === 'restoring' && !googleReturn && !publicInformation) return null
  if (realAuth && auth.user?.role === 'ADMIN') return <Navigate replace to="/admin" />
  const sessionUnavailable = realAuth && auth.status === 'network-error' && !publicInformation
  return <div className={`site-layout${homepage ? ' cinema-home' : ''}`}>
    <a className="skip-link" href="#site-content" onClick={event => {
      const main = event.currentTarget.parentElement?.querySelector('main')
      if (main) { event.preventDefault(); main.tabIndex = -1; main.focus({ preventScroll: false }) }
    }}>Đến nội dung</a>
    <SiteHeader homepage={homepage} />
    <div className="site-content" id="site-content">{sessionUnavailable ? <main role="alert">Chưa thể khôi phục phiên. Kiểm tra kết nối.<button onClick={() => void refreshSession().catch(() => {})}>Thử lại</button></main> : <Outlet />}</div>
    <SiteFooter />
    <CinemaChatWidget />
  </div>
}

import { finishGoogleReturn, realAuth, useAuth } from '../../features/auth/realSession'
import { AuthGuard } from '../../features/auth/AuthGuard'
import { lazy, Suspense, useEffect } from 'react'
import { BrowserRouter, Link, Navigate, Route, Routes, useLocation, useSearchParams } from 'react-router-dom'
import type { Location } from 'react-router-dom'
import { DemoNotice } from '../../shared/data/DemoNotice'
import { SiteLayout } from '../../shared/navigation/SiteLayout'
import { AdminEntryTransition } from '../../features/auth/AdminEntryTransition'
import { loadAdminPage } from '../../features/auth/adminPageLoader'
import { GoogleHandoffScreen, GoogleReturnCoordinator } from '../../features/auth/GoogleReturnCoordinator'
const BookingPage = lazy(() => import('../../features/customer/BookingPage'))
const OrdersPage = lazy(() => import('../../features/customer/OrdersPage'))
const AccountPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.AccountPage })))
const NotificationsPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.NotificationsPage })))
const NewsPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.NewsPage })))
const InfoPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.InfoPage })))
const HomePage = lazy(() => import('../../features/homepage/HomePage'))
const AdminPage = lazy(loadAdminPage)
const AuthPage = lazy(() => import('../../features/auth/AuthPage'))
const MovieDetailPage = lazy(() => import('../../features/movies/MovieDetailPage'))
const CinemaSchedulePage = lazy(() => import('../../features/movies/CinemaSchedulePage'))

function VnpayReturn() {
  const [params] = useSearchParams()
  const id = params.get('orderId') || ''
  return <Navigate replace to={/^[1-9]\d{0,18}$/.test(id) ? '/orders/' + id : '/orders'} />
}

function NotFoundPage() {
  return (
    <><main>
      <p className="eyebrow">404</p>
      <h1>Không tìm thấy trang</h1>
      <p>Đường dẫn này không tồn tại.</p>
      <Link to="/">Về trang chủ</Link>
    </main></>
  )
}

function RouterContent() {
  const auth = useAuth()
  const isAdmin = realAuth && auth.user?.role === 'ADMIN'
  const location = useLocation()
  const background = (location.state as { backgroundLocation?: Location } | null)?.backgroundLocation
  const isAuth = /^\/(login|register|forgot-password|reset-password)$/.test(location.pathname)
  const routeLocation = isAuth && background ? background : location
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [routeLocation.pathname])
  useEffect(() => {
    // Wait for the lazy route, then move keyboard context once, not on query/timer updates.
    const path = routeLocation.pathname
    document.title = path === '/' ? 'Cinema' : 'Cinema · Đang mở trang'
    let observer: MutationObserver | undefined
    function focusPage() {
      const heading = document.querySelector<HTMLElement>(isAuth ? '.auth-content h1' : 'main h1')
      if (!heading || heading.closest('[role="status"],.movie-loading')) return false
      document.title = path === '/' ? 'Cinema' : heading.textContent?.trim() + ' · Cinema'
      if (path !== '/' && !isAuth) { heading.tabIndex = -1; heading.focus({ preventScroll: true }) }
      observer?.disconnect(); return true
    }
    if (!focusPage()) { observer = new MutationObserver(focusPage); observer.observe(document.getElementById('root')!, { childList: true, subtree: true }) }
    return () => observer?.disconnect()
  }, [routeLocation.pathname, isAuth])
  useEffect(() => {
    if (!routeLocation.hash) return
    const frame = requestAnimationFrame(() => document.getElementById(routeLocation.hash.slice(1))?.scrollIntoView())
    return () => cancelAnimationFrame(frame)
  }, [routeLocation.hash])
  useEffect(() => {
    if (location.pathname !== '/login' && auth.googleHandoff === 'returning') finishGoogleReturn()
  }, [location.pathname, auth.googleHandoff])
  if (isAdmin && auth.adminEntry !== undefined) return <AdminEntryTransition key={auth.adminEntry} entry={auth.adminEntry} />
  if (auth.googleHandoff === 'leaving') return <GoogleHandoffScreen leaving />
  const routes = <Suspense fallback={null}>
      <Routes location={routeLocation}>
        <Route element={<SiteLayout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/login" element={<AuthPage />} />
        <Route path="/register" element={<AuthPage />} />
        <Route path="/forgot-password" element={<AuthPage />} />
        <Route path="/reset-password" element={<AuthPage />} />
        <Route path="/movies/:movieId" element={<MovieDetailPage />} />
        <Route path="/showtimes" element={<CinemaSchedulePage />} />
        <Route path="/booking" element={<AuthGuard><BookingPage /></AuthGuard>} />
        <Route path="/payment/vnpay/return" element={<VnpayReturn />} />
        <Route path="/payment/:orderId" element={<AuthGuard><OrdersPage /></AuthGuard>} />
        <Route path="/orders" element={<AuthGuard><OrdersPage /></AuthGuard>} />
        <Route path="/orders/:orderId" element={<AuthGuard><OrdersPage /></AuthGuard>} />
        <Route path="/account" element={<AuthGuard><AccountPage /></AuthGuard>} />
        <Route path="/notifications" element={<AuthGuard><NotificationsPage /></AuthGuard>} />
        <Route path="/news" element={<NewsPage />} />
        <Route path="/news/:articleId" element={<NewsPage />} />
        <Route path="/info/:slug" element={<InfoPage />} />
        <Route path="*" element={<NotFoundPage />} />
        </Route>
        <Route path="/admin/*" element={<AuthGuard admin><AdminPage /></AuthGuard>} />
      </Routes>
      {isAuth && background && !isAdmin && <AuthPage modal />}
      {(!realAuth || auth.status === 'anonymous' || auth.user?.role === 'CUSTOMER') && <DemoNotice />}
    </Suspense>
  return auth.googleHandoff === 'returning' ? <GoogleReturnCoordinator>{routes}</GoogleReturnCoordinator> : routes
}

export function AppRouter() {
  return <BrowserRouter><RouterContent /></BrowserRouter>
}

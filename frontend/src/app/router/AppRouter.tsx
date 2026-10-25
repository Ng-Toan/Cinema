import { lazy, Suspense, useEffect } from 'react'
import { BrowserRouter, Link, Route, Routes, useLocation } from 'react-router-dom'
import type { Location } from 'react-router-dom'
import { DemoNotice } from '../../shared/data/DemoNotice'
const BookingPage = lazy(() => import('../../features/customer/BookingPage'))
const OrdersPage = lazy(() => import('../../features/customer/OrdersPage'))
const AccountPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.AccountPage })))
const NotificationsPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.NotificationsPage })))
const NewsPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.NewsPage })))
const InfoPage = lazy(() => import('../../features/customer/AccountContentPages').then(m => ({ default: m.InfoPage })))
const HomePage = lazy(() => import('../../features/homepage/HomePage'))
const AuthPage = lazy(() => import('../../features/auth/AuthPage'))
const MovieDetailPage = lazy(() => import('../../features/movies/MovieDetailPage'))

function NotFoundPage() {
  return (
    <main>
      <p className="eyebrow">404</p>
      <h1>Không tìm thấy trang</h1>
      <p>Đường dẫn này không tồn tại.</p>
      <Link to="/">Về trang chủ</Link>
    </main>
  )
}

function RouterContent() {
  const location = useLocation()
  const background = (location.state as { backgroundLocation?: Location } | null)?.backgroundLocation
  const isAuth = /^\/(login|register|forgot-password|reset-password)$/.test(location.pathname)
  const routeLocation = isAuth && background ? background : location
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [routeLocation.pathname])
  useEffect(() => {
    if (!routeLocation.hash) return
    const frame = requestAnimationFrame(() => document.getElementById(routeLocation.hash.slice(1))?.scrollIntoView())
    return () => cancelAnimationFrame(frame)
  }, [routeLocation.hash])
  return <Suspense fallback={<main role="status">Đang mở Cinema…</main>}>
      <Routes location={routeLocation}>
        <Route path="/" element={<HomePage />} />
        <Route path="/login" element={<AuthPage />} />
        <Route path="/register" element={<AuthPage />} />
        <Route path="/forgot-password" element={<AuthPage />} />
        <Route path="/reset-password" element={<AuthPage />} />
        <Route path="/movies/:movieId" element={<MovieDetailPage />} />
        <Route path="/booking" element={<BookingPage />} />
        <Route path="/payment/:orderId" element={<OrdersPage />} />
        <Route path="/orders" element={<OrdersPage />} />
        <Route path="/orders/:orderId" element={<OrdersPage />} />
        <Route path="/account" element={<AccountPage />} />
        <Route path="/notifications" element={<NotificationsPage />} />
        <Route path="/news" element={<NewsPage />} />
        <Route path="/news/:articleId" element={<NewsPage />} />
        <Route path="/info/:slug" element={<InfoPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
      {isAuth && background && <AuthPage modal />}
      <DemoNotice />
    </Suspense>
}

export function AppRouter() {
  return <BrowserRouter><RouterContent /></BrowserRouter>
}

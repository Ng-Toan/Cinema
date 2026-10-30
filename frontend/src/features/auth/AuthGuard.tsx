import { type ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { realAuth, refreshSession, useAuth } from './realSession'
export function AuthGuard({ children, admin = false }: { children: ReactNode; admin?: boolean }) {
  const auth = useAuth(), location = useLocation()
  if (!realAuth) return children
  if (auth.status === 'restoring') return null
  if (auth.status === 'network-error') return <main role="alert">Chưa thể khôi phục phiên. Kiểm tra kết nối.<button onClick={() => void refreshSession().catch(() => {})}>Thử lại</button></main>
  if (!auth.user) return <Navigate replace to={'/login?returnTo=' + encodeURIComponent(location.pathname + location.search)} />
  if (admin && auth.user.role !== 'ADMIN') return <Navigate replace to="/" />
  if (!admin && auth.user.role === 'ADMIN') return <Navigate replace to="/admin" />
  return children
}

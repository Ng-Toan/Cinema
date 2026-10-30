import { logoutSession, realAuth, refreshSession, useAuth } from './realSession'
export function AuthStatus() {
  const auth = useAuth()
  if (!realAuth) return null
  if (auth.notice) return <aside role="alert" className="inline-alert">{auth.notice}</aside>
  if (auth.logoutFailed) return <aside role="alert" className="inline-alert">Đã xóa phiên trên màn hình; chưa xác nhận đăng xuất với máy chủ. <button onClick={() => void logoutSession().catch(() => { /* status keeps retry available */ })}>Thử đăng xuất lại</button></aside>
  if (auth.status === 'network-error') return <aside role="status" className="inline-alert">Chưa thể khôi phục phiên do kết nối hoặc dịch vụ. <button onClick={() => void refreshSession().catch(() => { /* state preserves recovery error */ })}>Kết nối lại</button></aside>
  return null
}

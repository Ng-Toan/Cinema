import AdminShell from './layout/AdminShell.jsx'
import './styles/admin.css'
import { AdminSignOut } from './AdminSignOut'
import { useLocation } from 'react-router-dom'

// Account API is independent of the remaining Admin demonstration screens.
export default function AdminPage() {
  const location = useLocation()
  const source = import.meta.env.VITE_CINEMA_ADMIN_DATA_SOURCE ?? 'mock'
  if (source !== 'mock' && !(source === 'api' && ['/admin/accounts', '/admin/movies'].includes(location.pathname))) return <section className="cinema-admin"><main>
    <h1>{source === 'api' ? 'Admin API chưa được kết nối' : 'Nguồn dữ liệu Admin không hợp lệ'}</h1>
    <AdminSignOut />
  </main></section>
  return <AdminShell />
}

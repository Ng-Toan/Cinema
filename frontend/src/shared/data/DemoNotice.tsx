import { catalogueSource } from '../../features/movies/catalogueSource'
import { realAuth } from '../../features/auth/realSession'
import { useLocation } from 'react-router-dom'
import { customerService } from '../../features/customer/customerService'
import { dataSource } from './config'
import { setDemoSession, useDemoSession } from '../../features/auth/demoSession'
export function DemoNotice() {
  const session = useDemoSession(), location = useLocation()
  if ((catalogueSource === 'api' && (location.pathname === '/' || location.pathname.startsWith('/movies/'))) || dataSource !== 'mock' || /^\/(admin|booking|payment|orders|account|notifications|news|info|showtimes)(\/|$)/.test(location.pathname)) return null
  return <aside className="demo-notice" aria-label="Chế độ demo"><span><b>Demo giao diện</b> · {realAuth ? 'Dữ liệu phim/đặt vé mô phỏng. Đăng nhập và đăng ký dùng API thật.' : 'Phim và tài khoản mô phỏng. Đăng ký dùng API thật.'}</span>{session && <button onClick={() => { customerService.clear(); setDemoSession(false) }}>Thoát demo</button>}</aside>
}

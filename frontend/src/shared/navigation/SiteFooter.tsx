import { Link, useLocation } from 'react-router-dom'
import './site-footer.css'

export function SiteFooter() {
  const homepage = useLocation().pathname === '/'
  const logo = <>C<span>◉</span>NEMA.</>
  return <footer className="cinema-site-footer">
    <div className="footer-top">{homepage ? <a href="#" className="logo" aria-label="CINEMA.">{logo}</a> : <Link to="/" className="logo" aria-label="CINEMA.">{logo}</Link>}<p>Mỗi lần đến rạp.<br />Một lần sống trong câu chuyện.</p><a href="#" onClick={event => { if (!homepage) { event.preventDefault(); window.scrollTo({ top: 0, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' }) } }}>Trở lại đầu trang ↑</a></div>
    <div className="footer-bottom"><span>© 2026 CINEMA · Bản thiết kế thử</span><Link to="/info/about">Về Cinema</Link><Link to="/news">Tin tức</Link><Link to="/orders">Đơn & vé</Link><Link to="/account">Tài khoản</Link><Link to="/notifications">Thông báo</Link><Link to="/info/policies">Chính sách</Link><Link to="/showtimes">Lịch chiếu & đặt vé</Link><span>MADE FOR THE BIG SCREEN.</span></div>
  </footer>
}

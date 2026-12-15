import { Link } from 'react-router-dom'
import { useState } from 'react'
import { ArrowUp, ExternalLink, Mail, MapPin, Phone, Clock3 } from 'lucide-react'
import { cinemaInfo, cinemaDirections, cinemaExplore, cinemaSupport } from '../config/cinemaInfo'
import './site-footer.css'

export function SiteFooter() {
  const [year] = useState(() => new Date().getFullYear())
  return <footer className="cinema-site-footer" aria-label="Thông tin và hỗ trợ Cinema">
    <div className="footer-grid">
      <div className="footer-brand-column"><Link to="/" className="footer-brand" aria-label="Cinema — Trang chủ"><img src="/brand/cinema-logo-full.png" alt="CINEMA — Theaters & Entertainment" width={148} height={141} decoding="async" /></Link>
        <p>Mỗi lần đến rạp.<br />Một lần sống trong câu chuyện.</p><p>Một không gian cho điện ảnh và những cuộc hẹn đáng nhớ.</p></div>
      <nav aria-label="Khám phá Cinema"><h2>Khám phá</h2><ul>{cinemaExplore.map(link => <li key={link.to}><Link to={link.to}>{link.label}</Link></li>)}</ul></nav>
      <nav aria-label="Hỗ trợ Cinema"><h2>Hỗ trợ</h2><ul>{cinemaSupport.map(link => <li key={link.to}><Link to={link.to}>{link.label}</Link></li>)}</ul></nav>
      <section className="footer-contact" aria-labelledby="footer-contact-heading"><h2 id="footer-contact-heading">Liên hệ</h2>
        <address><p><MapPin aria-hidden="true" /><span>{cinemaInfo.address}</span></p>
          <p><Clock3 aria-hidden="true" /><span>{cinemaInfo.hours}</span></p>
          <p><Phone aria-hidden="true" /><a href={cinemaInfo.phoneHref}>{cinemaInfo.phone}</a></p>
          <p><Mail aria-hidden="true" /><a href={'mailto:' + cinemaInfo.email}>{cinemaInfo.email}</a></p></address>
        <a className="footer-directions" href={cinemaDirections} target="_blank" rel="noopener noreferrer">Chỉ đường <ExternalLink size={14} aria-hidden="true" /><span className="footer-sr-only"> (mở Google Maps trong tab mới)</span></a>
      </section>
    </div>
    <div className="footer-bottom"><span>© {year} {cinemaInfo.name}. Bảo lưu mọi quyền.</span>
      <button type="button" onClick={() => window.scrollTo({ top: 0, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })}>Trở lại đầu trang <ArrowUp size={15} aria-hidden="true" /></button></div>
  </footer>
}

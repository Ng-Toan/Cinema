import { useState } from 'react'
import { Link, NavLink, useParams } from 'react-router-dom'
import { ArrowRight, CalendarDays, Clock3, Headphones, Mail, MapPin, Phone, ShieldCheck, Ticket } from 'lucide-react'
import { cinemaDirections, cinemaInfo, cinemaSupport } from '../../shared/config/cinemaInfo'
import './information.css'

const roomImage = '/information/auditorium.webp'
function Illustration({ src, alt, className = '', eager = false, width = 1600, height = 900 }: { src: string; alt: string; className?: string; eager?: boolean; width?: number; height?: number }) {
  const [failed, setFailed] = useState(false)
  return failed ? <div className={'info-image-fallback ' + className} role="img" aria-label={alt}>Không gian điện ảnh Cinema</div> :
    <img className={className} src={src} alt={alt} width={width} height={height} loading={eager ? 'eager' : 'lazy'} fetchPriority={eager ? 'high' : 'auto'} decoding="async" onError={() => setFailed(true)} />
}
function Directions({ className = '' }: { className?: string }) {
  return <a className={'info-directions ' + className} href={cinemaDirections} target="_blank" rel="noopener noreferrer">Chỉ đường trên Google Maps <ArrowRight size={18} aria-hidden="true" /><span className="info-sr-only"> (mở tab mới)</span></a>
}
function VisitDetails() {
  return <address className="info-contact-details">
    <div><MapPin aria-hidden="true" /><span><strong>Địa chỉ</strong>{cinemaInfo.address}</span></div>
    <div><Clock3 aria-hidden="true" /><span><strong>Giờ hoạt động</strong>{cinemaInfo.hours}</span></div>
    <div><Phone aria-hidden="true" /><span><strong>Điện thoại</strong><a href={cinemaInfo.phoneHref}>{cinemaInfo.phone}</a></span></div>
    <div><Mail aria-hidden="true" /><span><strong>Email</strong><a href={'mailto:' + cinemaInfo.email}>{cinemaInfo.email}</a></span></div>
  </address>
}
function LocationCard() {
  return <aside className="info-location" aria-label="Đường đến Cinema"><MapPin size={38} aria-hidden="true" /><p className="info-kicker">ĐIỂM HẸN ĐIỆN ẢNH</p><h3>Hẹn gặp bạn tại Cinema</h3>
    <p>{cinemaInfo.address}</p><Directions /><small>Mở Google Maps để xem vị trí theo địa chỉ và chọn lộ trình của bạn.</small></aside>
}
function SupportLinks() {
  const icons = [Headphones, Ticket, ShieldCheck]
  return <nav className="info-support-links" aria-label="Cần hỗ trợ thêm">{cinemaSupport.map((item, i) => {
    const Icon = icons[i]
    return <Link to={item.to} key={item.to}><Icon size={26} aria-hidden="true" /><span>{item.label}</span><ArrowRight size={20} aria-hidden="true" /></Link>
  })}</nav>
}
function About() {
  return <main className="info-main info-about">
    <section className="info-hero" aria-labelledby="about-heading"><Illustration src={roomImage} alt="Phòng chiếu với hàng ghế đỏ và lối đi ánh sáng ấm — ảnh minh họa" eager />
      <div className="info-hero-copy"><p className="info-kicker">CHÀO MỪNG ĐẾN CINEMA.</p><h1 id="about-heading">Một không gian<br />cho điện ảnh</h1><p>Chọn một bộ phim. Tận hưởng một buổi hẹn với điện ảnh.</p><Link className="info-primary" to="/showtimes">Xem lịch chiếu <ArrowRight size={19} aria-hidden="true" /></Link></div>
    </section>
    <section className="info-section editorial" aria-labelledby="experience-heading"><h2 id="experience-heading">Trải nghiệm tại Cinema</h2><p className="info-intro">Từ lúc chọn phim đến khi tìm được chỗ ngồi yêu thích, Cinema cùng bạn chuẩn bị cho một buổi xem phim trọn vẹn.</p>
      <div className="info-experiences">
        <article><Illustration src={roomImage} alt="Màn chiếu và không gian phòng chiếu — ảnh minh họa" /><div><h3>Không gian phòng chiếu</h3><p>Tìm phim và suất chiếu phù hợp với cuộc hẹn của bạn.</p><Link to="/showtimes">Khám phá lịch chiếu <ArrowRight size={17} aria-hidden="true" /></Link></div></article>
        <article><Illustration src="/information/seats.webp" width={800} height={600} alt="Ghế bọc đỏ và tay vịn trong phòng chiếu — ảnh minh họa" /><div><h3>Thường · VIP · Couple</h3><p>Chọn ghế trên sơ đồ của từng suất. Ghế Couple là một đôi gồm hai chỗ ngồi.</p></div></article>
        <article><div className="info-combo-images"><Illustration src="/homepage/assets/combo-popcorn-slim.webp" width={800} height={960} alt="Hộp bắp Cinema — ảnh minh họa" /><Illustration src="/homepage/assets/combo-drink-photo.webp" width={600} height={900} alt="Ly nước Cinema — ảnh minh họa" /></div><div><h3>Bắp &amp; nước</h3><p>Thêm bắp, nước hoặc combo vào đơn trước khi thanh toán.</p><Link to="/info/guide">Xem hướng dẫn đặt vé <ArrowRight size={17} aria-hidden="true" /></Link></div></article>
      </div><p className="info-image-caption">Hình ảnh minh họa không gian và trải nghiệm điện ảnh.</p>
    </section>
    <section className="info-section info-visit" aria-labelledby="visit-heading"><div><h2 id="visit-heading">Hẹn gặp bạn tại Cinema</h2><VisitDetails /></div><LocationCard /></section>
    <div className="info-section info-support-section"><SupportLinks /></div>
  </main>
}

const headings: Record<string, string> = { contact: 'Liên hệ Cinema', guide: 'Hướng dẫn đặt vé', policies: 'Chính sách' }
const guideSteps = [
  ['Chọn phim và suất chiếu', <>Khám phá <Link to="/#films">phim</Link> hoặc <Link to="/showtimes">lịch chiếu</Link>, chọn ngày và giờ phù hợp. Đăng nhập để tiếp tục đặt vé.</>],
  ['Chọn chỗ ngồi', <>Chọn từ 1 đến 8 chỗ trên sơ đồ. Ghế Couple gồm hai chỗ được chọn cùng nhau. Ghế được giữ tối đa 5 phút và không muộn hơn 15 phút trước giờ chiếu; tải lại hoặc đổi ghế không gia hạn lượt giữ.</>],
  ['Thêm bắp & nước', <>Chọn món và số lượng còn bán, kiểm tra tiền vé, tiền món và tổng đơn trước khi thanh toán. Giá và hạn giữ hiển thị theo kết quả từ hệ thống.</>],
  ['Thanh toán qua VNPAY', <>Mở VNPAY từ đơn trong thời gian còn được thanh toán. Cinema hiện dùng VNPAY Sandbox để kiểm thử, không phải giao dịch tiền thật. Trở về website chưa đồng nghĩa đơn đã được xác nhận.</>],
  ['Theo dõi đơn và xem vé', <>Vào <Link to="/orders">Đơn của tôi</Link> để kiểm tra kết quả. Chờ thanh toán nghĩa là chưa hoàn tất; đang kiểm tra nghĩa là kết quả chưa được xác nhận; đã xác nhận mới có vé đủ điều kiện. Nếu đóng trang VNPAY hoặc gặp timeout, xem lại đơn trước khi thanh toán tiếp và chỉ dùng nút thanh toán khi hệ thống cho phép.</>],
  ['Chuẩn bị cho buổi xem phim', <>Chi tiết đơn hiển thị một QR chung, chứa thông tin phim, suất, phòng, ghế và bắp nước. Quét bằng ứng dụng ngoài chỉ đọc text, không tự check-in. Đơn hủy, vé vô hiệu hoặc suất đã bắt đầu không còn QR xuất trình trên website.</>],
]
function Guide() {
  return <><p className="info-intro">Một buổi xem phim bắt đầu từ vài bước đơn giản.</p><ol className="info-guide-steps">{guideSteps.map(([title, body], i) => <li key={i}><span aria-hidden="true">{String(i + 1).padStart(2, '0')}</span><div><h2>{title}</h2><p>{body}</p></div></li>)}</ol>
    <aside className="info-note"><Clock3 size={22} aria-hidden="true" /><p>Kết quả thanh toán hoặc hoàn tiền chưa rõ cần được xác minh. Khi đối soát tự động tạm dừng, trạng thái chưa xác nhận vẫn được giữ nguyên; không có thời gian hoàn tất được bảo đảm.</p></aside><Link className="info-primary" to="/showtimes">Chọn suất chiếu <CalendarDays size={18} aria-hidden="true" /></Link></>
}
function Policies() {
  return <><p className="info-intro">Những điều cần biết khi đặt vé, hủy đơn và theo dõi hoàn tiền tại Cinema.</p>
    <section><h2>Giữ ghế và xác nhận đơn</h2><p>Hệ thống quyết định giá, tổng tiền và hạn giữ. Lượt giữ có thời hạn; đóng trang hoặc kết quả thanh toán chưa rõ không đồng nghĩa thanh toán thất bại. Chỉ đơn đã được hệ thống xác nhận mới phát hành vé.</p></section>
    <section><h2>Hủy toàn bộ đơn</h2><p>Chính chủ có thể hủy toàn bộ đơn đã xác nhận khi còn ít nhất 60 phút trước giờ chiếu. Hệ thống kiểm tra lại thời gian tại lúc xác nhận hủy. Đơn đủ điều kiện được hủy trực tiếp, không cần quản trị viên duyệt.</p><p>Sau khi hủy, toàn bộ vé của đơn bị vô hiệu và ghế được giải phóng theo trạng thái hiện có. Lịch sử đơn và giao dịch thanh toán được giữ để tra cứu. Không hỗ trợ hủy riêng từng ghế hoặc từng món.</p></section>
    <section><h2>Khoản hoàn tiền</h2><p>Yêu cầu hoàn của đơn hủy đủ điều kiện bao gồm toàn bộ tiền vé và bắp nước đã thanh toán. Việc hủy đơn và việc hoàn tiền là hai trạng thái riêng: đơn đã hủy không có nghĩa tiền đã được hoàn.</p><p>Khoản đang hoàn hoặc đang đối soát chưa được xác nhận hoàn tất. Chỉ trạng thái “Đã hoàn” mới thể hiện kết quả hoàn thành đã được xác minh. Nếu hoàn gặp lỗi hoặc chưa rõ kết quả, đơn vẫn bị hủy và vé vẫn vô hiệu. Theo dõi kết quả trong chi tiết đơn; thời gian xử lý phụ thuộc kết quả xác minh từ cổng thanh toán.</p></section>
    <section><h2>Thanh toán thử nghiệm</h2><p>Chặng hiện tại tích hợp VNPAY Sandbox phục vụ kiểm thử. Kết quả chưa xác định được giữ để đối soát; không tự coi là thành công hay thất bại. Theo dõi trạng thái trong Đơn của tôi và liên hệ Cinema khi cần hỗ trợ.</p></section>
    <section><h2>Thông tin cá nhân và tài khoản</h2><p>Cinema sử dụng thông tin tài khoản và lịch sử đặt vé để đăng nhập, quản lý đơn và hỗ trợ giao dịch. Điện thoại và ngày sinh trong hồ sơ là thông tin tùy chọn. Hệ thống không lưu mật khẩu dạng rõ; không chia sẻ mật khẩu hoặc mã xác thực với người khác.</p><p>QR chung không chứa tên khách, email, số điện thoại hoặc thông tin đăng nhập. QR là nội dung tĩnh: ảnh đã lưu vẫn có thể đọc được sau khi hủy và không phải bằng chứng vé còn hiệu lực. Đăng xuất khi sử dụng thiết bị chung.</p></section>
    <p>Cần hỏi thêm? <Link to="/info/contact">Liên hệ Cinema</Link>.</p></>
}
export default function InformationPage() {
  const { slug = '' } = useParams()
  if (slug === 'about') return <About />
  const title = headings[slug]
  return <main className="info-main info-reading"><header className="info-page-heading"><p className="info-kicker">CINEMA / THÔNG TIN &amp; HỖ TRỢ</p><h1>{title || 'Không tìm thấy nội dung'}</h1></header>
    <div className="info-reading-layout"><nav className="info-side-nav" aria-label="Thông tin Cinema"><NavLink to="/info/about">Về rạp</NavLink>{cinemaSupport.map(link => <NavLink key={link.to} to={link.to}>{link.label}</NavLink>)}</nav>
      <article className="info-reading-content editorial">{slug === 'contact' ? <><h2>Chúng tôi luôn sẵn sàng lắng nghe</h2><p>Liên hệ Cinema để được hỗ trợ về lịch chiếu, tài khoản hoặc đơn đặt vé. Khi hỏi về một đơn, bạn có thể cung cấp mã DON để việc tra cứu thuận tiện hơn; không gửi mật khẩu hoặc mã xác thực.</p><VisitDetails /><LocationCard /></> : slug === 'guide' ? <Guide /> : slug === 'policies' ? <Policies /> : <><h2>Trang bạn tìm không có ở đây</h2><Link to="/info/about">Về thông tin rạp</Link></>}</article>
    </div><SupportLinks />
  </main>
}

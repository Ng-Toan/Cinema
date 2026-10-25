// Frontend proposal only. These fixtures do not describe a confirmed backend API.
export const products = [
  { id: '101', name: 'Bắp rang', description: 'Bắp ngọt, phần vừa', price: 45000, max: 5, available: true, image: '/homepage/assets/combo-popcorn-slim.webp' },
  { id: '102', name: 'Nước giải khát', description: 'Ly nước mát cho buổi phim', price: 30000, max: 8, available: true, image: '/homepage/assets/combo-drink-photo.webp' },
  { id: '103', name: 'Bắp vị đặc biệt', description: 'Tạm hết trong bản demo', price: 55000, max: 3, available: false, image: '/homepage/assets/combo-kernel-photo.webp' },
]
// Only the existing standard seat category is illustrated; no new business seat type.
export const seats = Array.from({ length: 48 }, (_, i) => ({ id: String(1001 + i), row: 'ABCDEF'[Math.floor(i / 8)], number: i % 8 + 1, label: 'ABCDEF'[Math.floor(i / 8)] + (i % 8 + 1), type: 'Thường', price: 85000, state: i === 2 || i === 13 ? 'SOLD' : i === 21 ? 'HELD' : i === 40 ? 'DISABLED' : 'FREE' }))
export const seatStateLabels: Record<string, string> = { FREE: 'Trống', SELECTED: 'Đang chọn', HELD: 'Đang giữ', SOLD: 'Đã bán', DISABLED: 'Không sử dụng' }
export const orderLabels = { PENDING: 'Chờ xác nhận', CONFIRMED: 'Đã thanh toán', FAILED: 'Thanh toán thất bại', CANCELLED: 'Đã hủy', EXPIRED: 'Hết hạn', REFUND_PENDING: 'Hoàn đang xử lý', REFUNDED: 'Đã hoàn demo', REFUND_FAILED: 'Hoàn thất bại' }
export const articles = [
  { id: '1', title: 'Một buổi hẹn với màn ảnh lớn', category: 'Cảm hứng', image: '/homepage/assets/booking-wall/interstellar.webp', summary: 'Dành một buổi tối cho câu chuyện bạn yêu thích.', body: ['Có những câu chuyện cần một khoảng tối vừa đủ để chúng ta lắng nghe. Màn ảnh lớn mang đến một cách gặp gỡ khác với thế giới điện ảnh.', 'Bài viết minh họa cho giao diện Cinema. Nội dung biên tập chính thức sẽ được cập nhật khi hệ thống vận hành.'] },
  { id: '2', title: 'Chuẩn bị cho buổi phim của bạn', category: 'Trải nghiệm', image: '/homepage/assets/cinema-movie-time.jpg', summary: 'Chọn suất phù hợp và tận hưởng khoảng thời gian ở rạp.', body: ['Bạn có thể chọn phim, ngày và giờ trước khi tìm vị trí ngồi phù hợp. Hãy kiểm tra lại các lựa chọn tại bước xác nhận.', 'Thông tin này minh họa hành trình trên website, không thay thế hướng dẫn hoặc chính sách vận hành chính thức.'] },
  { id: '3', title: 'Âm thanh kể câu chuyện', category: 'Điện ảnh', image: '/homepage/assets/booking-wall/dune.webp', summary: 'Những chi tiết nhỏ làm nên trải nghiệm lớn.', body: ['Tiếng bước chân, khoảng lặng và một giai điệu đều góp phần dẫn dắt cảm xúc trong bộ phim.', 'Nội dung demo, không công bố thông số thiết bị của một rạp thực tế.'] },
]
export const infoPages: Record<string, { title: string; paragraphs: string[] }> = {
  about: { title: 'Một không gian cho điện ảnh', paragraphs: ['Cinema là dự án website đặt vé cho một rạp, nhiều phòng. Hình ảnh và dữ liệu hiện tại phục vụ trình diễn UI.', 'Địa chỉ, giờ hoạt động và thông số rạp chưa được cung cấp. Chúng tôi sẽ công bố thông tin đã xác nhận tại đây.'] },
  contact: { title: 'Liên hệ Cinema', paragraphs: ['Hotline, email hỗ trợ và địa chỉ chưa được chủ dự án xác nhận.', 'Bản demo không tiếp nhận yêu cầu hỗ trợ hoặc thu thập thông tin liên hệ.'] },
  guide: { title: 'Buổi phim bắt đầu từ đây', paragraphs: ['1. Chọn phim và suất. Đăng nhập demo để tiếp tục.', '2. Chọn 1–8 ghế, thêm bắp nước nếu muốn và kiểm tra tóm tắt.', '3. Thanh toán demo, xem kết quả, đơn và vé minh họa. Không có tiền thật được thu.'] },
  policies: { title: 'Chính sách & quyền riêng tư', paragraphs: ['Đây là bản minh họa UI, chưa phải điều khoản dịch vụ chính thức. Chưa có chính sách pháp lý để công bố.', 'Luồng demo tham chiếu quy tắc dự án: giữ ghế tối đa 5 phút và trước giờ chiếu 15 phút; hủy toàn đơn đã xác nhận khi còn ít nhất 60 phút, gồm vé và bắp nước.', 'Dữ liệu demo chỉ lưu trong phiên trình duyệt và được xóa khi đăng xuất demo. Không nhập dữ liệu hoặc mật khẩu thật để thử nghiệm. Đăng ký/OTP là chức năng thật riêng biệt.'] },
}

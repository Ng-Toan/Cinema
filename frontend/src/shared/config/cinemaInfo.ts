// Public information confirmed by the owner. Hours do not change scheduling rules.
export const cinemaInfo = {
  name: 'Cinema',
  address: '450-451 Đ. Lê Văn Việt, Tăng Nhơn Phú, Hồ Chí Minh, Việt Nam',
  hours: '09:00–01:00 hôm sau, hằng ngày',
  email: 'ngtoan8906@gmail.com',
  phone: '0586 717 119',
  phoneHref: 'tel:+84586717119',
} as const
export const cinemaDirections = 'https://www.google.com/maps/search/?api=1&query=' + encodeURIComponent(cinemaInfo.address)
export const cinemaExplore = [
  { to: '/#films', label: 'Phim' }, { to: '/showtimes', label: 'Lịch chiếu' },
  { to: '/news', label: 'Tin tức' }, { to: '/info/about', label: 'Về rạp' },
] as const
export const cinemaSupport = [
  { to: '/info/contact', label: 'Liên hệ' }, { to: '/info/guide', label: 'Hướng dẫn đặt vé' },
  { to: '/info/policies', label: 'Chính sách' },
] as const

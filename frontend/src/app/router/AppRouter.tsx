import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'

function HomePage() {
  return (
    <main>
      <p className="eyebrow">Chào mừng đến với</p>
      <h1>Cinema</h1>
      <p>Khám phá điện ảnh, cùng nhau trải nghiệm.</p>
    </main>
  )
}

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

export function AppRouter() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </BrowserRouter>
  )
}

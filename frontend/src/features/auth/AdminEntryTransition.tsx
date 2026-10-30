import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { loadAdminPage } from './adminPageLoader'
import { finishAdminEntry } from './realSession'
import './admin-entry-transition.css'

export function AdminEntryTransition({ entry }: { entry: number }) {
  const navigate = useNavigate(), location = useLocation()
  const [progress, setProgress] = useState(0), [error, setError] = useState(false)
  useEffect(() => {
    if (location.pathname !== '/admin' || location.state) navigate('/admin', { replace: true })
  }, [navigate, location.pathname, location.state])
  useEffect(() => {
    let active = true, ready = false, failed = false, frame = 0, finishFrame = 0
    const start = performance.now()
    void loadAdminPage().then(() => { ready = true }).catch(() => { failed = true; if (active) setError(true) })
    const tick = (now: number) => {
      if (!active || failed) return
      const elapsed = Math.max(0, now - start)
      if (elapsed >= 1000 && ready) {
        setProgress(100)
        // Paint the completed bar before revealing the already loaded Admin route.
        frame = requestAnimationFrame(() => { finishFrame = requestAnimationFrame(() => { if (active) finishAdminEntry(entry) }) })
        return
      }
      setProgress(previous => Math.max(previous, Math.min(99, Math.floor(elapsed / 1000 * 100))))
      frame = requestAnimationFrame(tick)
    }
    frame = requestAnimationFrame(tick)
    return () => { active = false; cancelAnimationFrame(frame); cancelAnimationFrame(finishFrame) }
  }, [entry])
  return <main className="admin-entry" role="status" aria-busy={!error}>
    <div className="admin-entry__panel">
      <span className="admin-entry__brand">CINEMA<span> / ADMIN</span></span>
      <h1>Đang mở trang quản trị</h1>
      <p>Chuẩn bị không gian làm việc của bạn.</p>
      <div className="admin-entry__track" role="progressbar" aria-label="Tiến trình vào trang quản trị" aria-valuemin={0} aria-valuemax={100} aria-valuenow={progress}>
        <span style={{ transform: `scaleX(${progress / 100})` }} />
      </div>
      <span className="admin-entry__percent" aria-hidden="true">{progress}%</span>
      {error && <div role="alert"><p>Chưa tải được trang quản trị. Kiểm tra kết nối rồi thử lại.</p><button onClick={() => window.location.reload()}>Thử lại</button></div>}
    </div>
  </main>
}

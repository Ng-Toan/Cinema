import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { logoutSession, realAuth } from '../auth/realSession'
import { LogOut } from 'lucide-react'

export function AdminSignOut({ iconOnly = false }: { iconOnly?: boolean }) {
  const navigate = useNavigate(), [busy, setBusy] = useState(false)
  if (!realAuth) return <Link to="/" className={iconOnly ? 'icon-button' : undefined} aria-label="Về website khách hàng" title="Về website khách hàng">{iconOnly ? <LogOut size={17} strokeWidth={1.6} /> : 'Về website khách hàng'}</Link>
  const label = busy ? 'Đang đăng xuất…' : 'Đăng xuất'
  return <button type="button" className={iconOnly ? 'icon-button' : undefined} aria-label={label} title={label} disabled={busy} onClick={() => {
    setBusy(true)
    void logoutSession().then(() => navigate('/login', { replace: true }))
      .catch(() => { /* AuthStatus offers the existing logout retry. */ })
      .finally(() => setBusy(false))
  }}>{iconOnly ? <LogOut size={17} strokeWidth={1.6} aria-hidden="true" /> : label}</button>
}

import type { ReactNode } from 'react'
import { useGoogleReturn } from './useGoogleReturn'
import { GoogleReturnContext } from './googleReturnContext'
import './admin-entry-transition.css'

export function GoogleHandoffScreen({ leaving = false }: { leaving?: boolean }) {
  return <main className="admin-entry google-handoff" role="status" aria-busy="true">
    <div className="admin-entry__panel">
      <span className="admin-entry__brand">CINEMA</span>
      <h1>{leaving ? 'Đang chuyển tới Google' : 'Đang hoàn tất đăng nhập'}</h1>
      <p>Vui lòng chờ trong giây lát.</p>
    </div>
  </main>
}

export function GoogleReturnCoordinator({ children }: { children: ReactNode }) {
  const google = useGoogleReturn(true)
  return <GoogleReturnContext.Provider value={google}>
    {google.pending ? <GoogleHandoffScreen /> : children}
  </GoogleReturnContext.Provider>
}

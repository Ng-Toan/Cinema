import { useEffect, useRef } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { useCinemaSession as useDemoSession } from '../auth/demoSession'
import { QuickBooking } from '../movies/QuickBooking'
import { HomepageMarkup } from './HomepageMarkup'
import { mountHomepage } from './effects'
import './vendor/lenis-1.3.27.css'
import './style.css'
import './scroll.css'
import './hero-video.css'
import './video-sync.css'
import './banner-type.css'
import './premiere-ticket.css'
import './header-top.css'
import './film-gallery.css'
import './performance.css'
import './experience-motion.css'
import './combo-scene.css'
import './theater-scenes.css'
import './booking-wall.css'
import './integration.css'

export default function HomePage() {
  const session = useDemoSession()
  const root = useRef<HTMLDivElement>(null)
  const [params, setParams] = useSearchParams()
  const quickBooking = params.get('booking') === '1'
  const navigate = useNavigate(), location = useLocation()
  useEffect(() => {
    if (!location.hash) return
    const frame = requestAnimationFrame(() => document.getElementById(location.hash.slice(1))?.scrollIntoView())
    return () => cancelAnimationFrame(frame)
  }, [location.hash])
  useEffect(() => {
    let cancelled = false, cleanup: (() => void) | undefined
    // StrictMode's rehearsal is cancelled before any imperative scene mutates JSX.
    queueMicrotask(() => { if (!cancelled && root.current) cleanup = mountHomepage(root.current) })
    return () => { cancelled = true; cleanup?.() }
  }, [])
  return <div className="homepage-content" ref={root} onClick={event => {
    const target = (event.target as HTMLElement).closest('[data-auth], [data-booking]')
    if (target?.hasAttribute('data-auth')) navigate(session ? '/account' : `/login?returnTo=${encodeURIComponent(location.pathname + location.search + location.hash)}`, { state: { backgroundLocation: location } })
    if (target?.hasAttribute('data-booking')) { const next = new URLSearchParams(params); next.set('booking', '1'); setParams(next, { replace: true }) }
  }}>
    <HomepageMarkup />
    {quickBooking && <QuickBooking onClose={() => { const next = new URLSearchParams(params); next.delete('booking'); setParams(next, { replace: true }) }} />}
  </div>
}

import { realAuth, useAuth } from './realSession'
import { useSyncExternalStore } from 'react'
import { dataSource } from '../../shared/data/config'
export type DemoSession = { kind: 'demo'; displayName: string }
const key = 'cinema.demo.session.v1'
const listeners = new Set<() => void>()
let session: DemoSession | null = null
if (typeof sessionStorage !== 'undefined') {
  try { const saved = JSON.parse(sessionStorage.getItem(key) || 'null'); if (saved?.kind === 'demo') session = { kind: 'demo', displayName: 'Khách demo' } } catch { /* unavailable storage */ }
}
function subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener) } }
export function setDemoSession(active: boolean) {
  session = active ? { kind: 'demo', displayName: 'Khách demo' } : null
  try { if (session) sessionStorage.setItem(key, JSON.stringify(session)); else sessionStorage.removeItem(key) } catch { /* memory-only session is sufficient */ }
  listeners.forEach(listener => listener())
}
export function useDemoSession() { const snapshot = useSyncExternalStore(subscribe, () => session, () => null); return !realAuth && dataSource === 'mock' ? snapshot : null }


export function useCinemaSession() { const auth = useAuth(), demo = useDemoSession(); return realAuth ? (auth.user ? { kind: 'real' as const, displayName: auth.user.fullName } : null) : demo }

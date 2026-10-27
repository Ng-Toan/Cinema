import axios from 'axios'
import { useSyncExternalStore } from 'react'
import { safeReturnTo } from './returnTo'
import { rememberEmail } from './rememberedEmail'

export const realAuth = (import.meta.env.VITE_CINEMA_AUTH_SOURCE ?? 'api') === 'api'
if (!['api', 'demo'].includes(import.meta.env.VITE_CINEMA_AUTH_SOURCE ?? 'api')) throw new Error('Nguồn xác thực không hợp lệ')
export type User = { accountId: string; fullName: string; email: string; role: 'CUSTOMER' | 'ADMIN' }
type Credentials = { accessToken: string; expiresAt: string; user: User }
type State = { status: 'restoring' | 'anonymous' | 'authenticated' | 'network-error'; user: User | null; logoutFailed?: boolean }
const http = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL, withCredentials: true, timeout: 15000 })
let loggingOut = false
let state: State = { status: realAuth ? 'restoring' : 'anonymous', user: null }
let credentials: Credentials | null = null, epoch = 0, pending: Promise<void> | null = null
const listeners = new Set<() => void>()
const channel = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('cinema.auth.v1') : null
function emit() { listeners.forEach(listener => listener()) }
function clear(status: State['status'] = 'anonymous') {
  epoch++; credentials = null; state = { status, user: null }; window.dispatchEvent(new Event('cinema:private-clear')); emit()
}
function accept(value: Credentials) {
  if (!value || typeof value.accessToken !== 'string' || typeof value.user?.accountId !== 'string' || !['CUSTOMER', 'ADMIN'].includes(value.user.role)) throw new Error('Phản hồi xác thực không hợp lệ')
  if (state.user?.accountId !== value.user.accountId) window.dispatchEvent(new Event('cinema:private-clear'))
  rememberEmail(value.user.email)
  credentials = value; state = { status: 'authenticated', user: value.user }; emit()
}
channel?.addEventListener('message', event => {
  if (!realAuth) return
  if (event.data?.type === 'logout' || event.data?.type === 'google-reset') { clear(); try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* server still cancels obsolete grants */ } }
  if (event.data?.type === 'session' && !loggingOut) { epoch++; accept(event.data.value) }
})
async function lock<T>(action: () => Promise<T>): Promise<T> {
  if (navigator.locks && channel) return navigator.locks.request('cinema.auth.cookie', action)
  // Without cross-tab locks, never automatically rotate shared cookies: require login.
  throw new Error('Trình duyệt cần hỗ trợ Web Locks và BroadcastChannel để quản lý phiên an toàn. Vui lòng dùng trình duyệt mới.')
}
async function csrf() { return (await http.get<{ token: string; headerName: string }>('/api/auth/csrf')).data }
async function post(path: string, body?: unknown) {
  const token = await csrf()
  return http.post(path, body, { headers: { [token.headerName]: token.token } })
}
export async function refreshSession(force = false) {
  if (pending) return pending
  const before = credentials, generation = epoch
  pending = lock(async () => {
    if (generation !== epoch || (credentials !== before && credentials)) return
    if (!force && credentials && Date.parse(credentials.expiresAt) - Date.now() > 30000) return
    try {
      const response = await post('/api/auth/refresh')
      if (generation !== epoch) return
      accept(response.data); channel?.postMessage({ type: 'session', value: response.data })
    } catch (error) {
      if (generation === epoch) {
        if (axios.isAxiosError(error) && error.response?.status === 401) { clear(); channel?.postMessage({ type: 'logout' }) }
        else { credentials = null; state = { status: 'network-error', user: null }; emit() }
      }
      throw error
    }
  }).catch(error => { if (generation === epoch && state.status === 'restoring') { state = { status: 'network-error', user: null }; emit() } throw error }).finally(() => { pending = null })
  return pending
}
export async function loginSession(email: string, password: string) {
  return lock(async () => {
    clear(); const generation = epoch
    try {
      const response = await post('/api/auth/login', { email, password })
      if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng thử lại.')
      accept(response.data); channel?.postMessage({ type: 'session', value: response.data }); return response.data.user as User
    } catch (error) {
      if (axios.isAxiosError(error)) throw new Error(error.response?.data?.message || 'Không thể đăng nhập. Kiểm tra thông tin hoặc kết nối rồi thử lại.', { cause: error })
      throw error
    }
  })
}
export async function logoutSession() {
  loggingOut = true
  clear(); channel?.postMessage({ type: 'logout' })
  try { await lock(async () => { await post('/api/auth/logout'); clear(); channel?.postMessage({ type: 'logout' }) }) }
  catch (error) { state = { ...state, logoutFailed: true }; emit(); throw error }
  finally { loggingOut = false }
}
export function getAccessToken() { return credentials?.accessToken }
export function getAuthEpoch() { return epoch }
export function useAuth() { return useSyncExternalStore(listener => { listeners.add(listener); return () => { listeners.delete(listener) } }, () => state) }
export function restoreSession() { if (realAuth && !googleReturnOutcome()) void refreshSession().catch(() => { /* state displays recovery failure */ }) }

export function googleReturnOutcome(): 'complete' | 'cancelled' | 'failed' | null {
  if (!realAuth || window.location.pathname !== '/login') return null
  const result = new URLSearchParams(window.location.search).get('google')
  if (result === 'complete' || result === 'cancelled' || result === 'failed') return result
  try { if (sessionStorage.getItem('cinema.google.pending.v1') === 'true') return 'complete' } catch { /* no local grant */ }
  return null
}
export function settleGoogleReturnFailure() { if (state.status === 'restoring') clear() }
let googleCompletion: Promise<string> | null = null
export async function googleCapability() {
  if (!realAuth) return false
  try { return (await http.get<{ enabled: boolean }>('/api/auth/google/capability')).data.enabled === true } catch { return false }
}
export async function startGoogle(returnTo: string) {
  return lock(async () => {
    if (!realAuth || state.status !== 'anonymous') throw new Error('Hãy đăng xuất hoặc hoàn tất khôi phục phiên trước khi đăng nhập Google.')
    const result = await post('/api/auth/google/start', { returnTo: safeReturnTo(returnTo) })
    if (result.data.authorizationPath !== '/oauth2/authorization/google') throw new Error('Không thể bắt đầu đăng nhập Google.')
    // Public UX marker only; no OAuth state, nonce, credential or account data in storage.
    try { sessionStorage.setItem('cinema.google.pending.v1', 'true') } catch {
      await post('/api/auth/google/cancel'); throw new Error('Cần cho phép lưu trạng thái tạm của tab để tiếp tục Google.')
    }
    clear(); channel?.postMessage({ type: 'google-reset' })
    window.location.assign(new URL('/oauth2/authorization/google', http.defaults.baseURL || window.location.origin).href)
  }).catch(error => {
    if (axios.isAxiosError(error)) throw new Error(error.response?.data?.code === 'already_signed_in' ? 'Bạn đang có phiên đăng nhập. Hãy đăng xuất trước khi dùng Google.' : 'Chưa thể bắt đầu Google. Kiểm tra kết nối hoặc thử lại sau.', { cause: error })
    throw error
  })
}
export function completeGoogle(fullName?: string): Promise<string> {
  if (googleCompletion) return googleCompletion
  googleCompletion = lock(async () => {
    const generation = epoch
    let marker = false
    try { marker = sessionStorage.getItem('cinema.google.pending.v1') === 'true' } catch { /* fail closed for a missing grant */ }
    let target = '/'
    if (marker) {
      const response = await post('/api/auth/google/complete', fullName === undefined ? undefined : { fullName })
      target = safeReturnTo(response.data.returnTo)
    }
    if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng bắt đầu đăng nhập lại.')
    const response = await post('/api/auth/refresh')
    if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng bắt đầu đăng nhập lại.')
    clear(); channel?.postMessage({ type: 'google-reset' }); accept(response.data); channel?.postMessage({ type: 'session', value: response.data })
    try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* no credential persisted */ }
    if (marker) await post('/api/auth/google/finish').catch(() => { /* bounded server TTL also removes the transient grant */ })
    return response.data.user.role !== 'ADMIN' && /^\/admin([/?#]|$)/.test(target) ? '/' : target
  }).finally(() => { googleCompletion = null })
  return googleCompletion
}
export async function cancelGoogle() {
  let ownFlow = false
  try { ownFlow = sessionStorage.getItem('cinema.google.pending.v1') === 'true' } catch { /* no local grant */ }
  if (!ownFlow) return
  try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* memory is cleared below */ }
  return lock(async () => { if (state.status !== 'authenticated') clear(); await post('/api/auth/google/cancel') })
}

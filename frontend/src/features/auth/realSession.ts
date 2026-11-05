import axios from 'axios'
import { useSyncExternalStore } from 'react'
import { loginDestination, safeReturnTo } from './returnTo'
import { rememberEmail } from './rememberedEmail'

export const realAuth = (import.meta.env.VITE_CINEMA_AUTH_SOURCE ?? 'api') === 'api'
if (!['api', 'demo'].includes(import.meta.env.VITE_CINEMA_AUTH_SOURCE ?? 'api')) throw new Error('Nguồn xác thực không hợp lệ')
export type User = { accountId: string; fullName: string; email: string; role: 'CUSTOMER' | 'ADMIN'; phone?: string | null; dateOfBirth?: string | null; emailVerified?: boolean; hasPassword?: boolean; googleLinked?: boolean; avatarUrl?: string | null; profileVersion?: number }
type Credentials = { accessToken: string; expiresAt: string; user: User; sessionFamily?:string; replacesFamily?:string|null }
type State = { status: 'restoring' | 'anonymous' | 'authenticated' | 'network-error'; user: User | null; logoutFailed?: boolean; notice?:string; adminEntry?:number; googleHandoff?:'leaving'|'returning' }
const http = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL, withCredentials: true, timeout: 15000 })
let loggingOut = false
let state: State = { status: realAuth ? 'restoring' : 'anonymous', user: null, googleHandoff: googleReturnOutcome() === 'complete' ? 'returning' : undefined }
let credentials: Credentials | null = null, epoch = 0, pending: Promise<void> | null = null
const listeners = new Set<() => void>()
// Retire only session-family identifiers in memory. Tokens/proofs are never persisted.
const retiredFamilies=new Set<string>()
const channel = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('cinema.auth.v1') : null
function emit() { listeners.forEach(listener => listener()) }
function clear(status: State['status'] = 'anonymous', googleHandoff?: State['googleHandoff']) {
  epoch++; credentials = null; state = { status, user: null, googleHandoff }; window.dispatchEvent(new Event('cinema:private-clear')); emit()
}
function passwordResultUnknown(){clear();state={...state,notice:'Chưa thể xác nhận kết quả đổi mật khẩu. Vui lòng đăng nhập lại để kiểm tra. Thao tác không được tự gửi lại.'};emit()}
let adminEntrySequence = 0
function accept(value: Credentials, entering = false) {
  if (!value || typeof value.accessToken !== 'string' || typeof value.user?.accountId !== 'string' || !['CUSTOMER', 'ADMIN'].includes(value.user.role)) throw new Error('Phản hồi xác thực không hợp lệ')
  if (state.user?.accountId !== value.user.accountId) window.dispatchEvent(new Event('cinema:private-clear'))
  rememberEmail(value.user.email)
  if(state.user?.accountId===value.user.accountId && (state.user.profileVersion??0)>(value.user.profileVersion??0))value={...value,user:state.user}
  const adminEntry = value.user.role === 'ADMIN' ? (entering ? ++adminEntrySequence : state.adminEntry) : undefined
  const googleHandoff = entering && value.user.role === 'CUSTOMER' ? state.googleHandoff : undefined
  credentials = value; state = { status: 'authenticated', user: value.user, adminEntry, googleHandoff }; emit()
}
export function finishGoogleReturn() {
  if (state.googleHandoff !== 'returning') return
  state = { ...state, googleHandoff: undefined }; emit()
}
export function finishAdminEntry(entry: number) {
  if (state.adminEntry !== entry) return
  state = { ...state, adminEntry: undefined }; emit()
}
channel?.addEventListener('message', event => {
  if (!realAuth) return
  if (event.data?.type === 'logout' || event.data?.type === 'google-reset') { clear('anonymous', event.data.type === 'google-reset' && state.googleHandoff === 'returning' ? 'returning' : undefined); try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* server still cancels obsolete grants */ } }
  if(event.data?.type==='session-invalidated'&&typeof event.data.family==='string'&&credentials?.sessionFamily===event.data.family&&!retiredFamilies.has(event.data.family))clear()
  if (event.data?.type === 'session' && !loggingOut && !retiredFamilies.has(event.data.value?.sessionFamily)) { epoch++; accept(event.data.value) }
  if (event.data?.type === 'profile') applyProfile(event.data.user)
  if(event.data?.type==='session-replaced'&&typeof event.data.previousFamily==='string'&&event.data.value?.replacesFamily===event.data.previousFamily){
    retiredFamilies.add(event.data.previousFamily)
    if(!loggingOut&&credentials?.sessionFamily===event.data.previousFamily&&state.user?.accountId===event.data.value?.user?.accountId&&!retiredFamilies.has(event.data.value?.sessionFamily)){epoch++;accept(event.data.value);window.dispatchEvent(new Event('cinema:private-clear'))}
  }
  if(event.data?.type==='session-lost'&&typeof event.data.previousFamily==='string'){retiredFamilies.add(event.data.previousFamily);if(credentials?.sessionFamily===event.data.previousFamily)passwordResultUnknown()}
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
        if (axios.isAxiosError(error) && error.response?.status === 401) { clear(); channel?.postMessage({ type: 'session-invalidated',family:before?.sessionFamily }) }
        else { credentials = null; state = { status: 'network-error', user: null }; emit() }
      }
      throw error
    }
  }).catch(error => { if (generation === epoch && state.status === 'restoring') { state = { status: 'network-error', user: null }; emit() } throw error }).finally(() => { pending = null })
  return pending
}
export async function loginSession(email: string, password: string) {
  return lock(async () => {
    clear('anonymous', state.googleHandoff === 'returning' ? 'returning' : undefined); const generation = epoch
    try {
      const response = await post('/api/auth/login', { email, password })
      if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng thử lại.')
      accept(response.data, true); channel?.postMessage({ type: 'session', value: response.data }); return response.data.user as User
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
/** A protected mutation shares the auth cookie lock and never retries its POST. */
export async function authenticatedPost<T>(path: string, body: unknown, method: 'POST' | 'PATCH' | 'DELETE' = 'POST', idempotencyKey?: string): Promise<T> {
  if (!path.startsWith('/api/') || path.includes('://') || path.includes('\\')) throw new Error('Đường dẫn API không hợp lệ.')
  const generation = epoch
  await refreshSession()
  return lock(async () => {
    const before = credentials
    if (!before || generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng tải lại.')
    const token = await csrf()
    if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng tải lại.')
    try {
      const response = await http.request<T>({url: path, data: body, method, headers: { Authorization: 'Bearer ' + before.accessToken, [token.headerName]: token.token, ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}) } })
      if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng tải lại trạng thái.')
      return response.data
    } catch (error) {
      if (generation === epoch && axios.isAxiosError(error) && error.response?.status === 401) {
        clear(); channel?.postMessage({ type: 'session-invalidated', family: before.sessionFamily })
      }
      throw error
    }
  })
}
export function useAuth() { return useSyncExternalStore(listener => { listeners.add(listener); return () => { listeners.delete(listener) } }, () => state) }
export function restoreSession() { if (realAuth && state.googleHandoff !== 'returning' && !googleReturnOutcome()) void refreshSession().catch(() => { /* state displays recovery failure */ }) }

function applyProfile(user: User) {
  if(!credentials || state.user?.accountId!==user.accountId || (state.user.profileVersion??0)>(user.profileVersion??0))return
  credentials={...credentials,user};state={...state,user};emit()
}
export async function accountRequest<T>(path='',body?: unknown,method: 'GET'|'POST'|'PATCH'='POST',signOut=false): Promise<T> {
  await refreshSession()
  return lock(async()=>{
    const generation=epoch,requestFamily=credentials?.sessionFamily
    if(!credentials)throw new Error('Vui lòng đăng nhập lại.')
    const token=method==='GET'?null:await csrf()
    let response
    try{response=await http.request<T>({url:'/api/auth/account'+path,method,data:body,headers:{Authorization:'Bearer '+credentials.accessToken,...(token?{[token.headerName]:token.token}:{})}})}
    catch(error){
      if(generation===epoch && axios.isAxiosError(error) && (!error.response || error.response.status>=500)){
        // Read after an ambiguous mutation; never repeat password/link/unlink requests automatically.
        try{const current=await http.get<User>('/api/auth/account',{headers:{Authorization:'Bearer '+credentials.accessToken}});if(generation===epoch){applyProfile(current.data);channel?.postMessage({type:'profile',user:current.data})}}
        catch(readError){if(generation===epoch&&axios.isAxiosError(readError)&&readError.response?.status===401){clear();channel?.postMessage({type:'session-invalidated',family:requestFamily})}}
      }
      throw error
    }
    if(generation!==epoch)throw new Error('Phiên đã thay đổi. Vui lòng tải lại trạng thái.')
    if(signOut){clear();channel?.postMessage({type:'logout'})}
    return response.data
  })
}
export async function loadAccount(){const generation=epoch;const user=await accountRequest<User>('',undefined,'GET');if(generation===epoch)applyProfile(user);return user}
export async function saveAccount(fields: unknown){const user=await accountRequest<User>('',fields,'PATCH');applyProfile(user);channel?.postMessage({type:'profile',user});return user}
export async function completeAccountGoogle(){const result=await accountRequest<{passwordReady:boolean;user:User|null}>('/google/complete');if(result.user){applyProfile(result.user);channel?.postMessage({type:'profile',user:result.user})}return result}
export async function changeAccountPassword(path:'/password'|'/password/setup',body:unknown):Promise<void>{
  await refreshSession()
  return lock(async()=>{
    const generation=epoch,before=credentials,previousFamily=before?.sessionFamily
    if(!before||!previousFamily)throw new Error('Vui lòng tải lại phiên trước khi thay đổi mật khẩu.')
    const token=await csrf()
    if(generation!==epoch)throw new Error('Phiên đã thay đổi. Vui lòng kiểm tra lại tài khoản.')
    try{
      const response=await http.post<Credentials>('/api/auth/account'+path,body,{headers:{Authorization:'Bearer '+before.accessToken,[token.headerName]:token.token}})
      if(generation!==epoch)throw new Error('Phiên đã thay đổi. Vui lòng đăng nhập lại để xác nhận kết quả.')
      const value=response.data
      if(!value?.sessionFamily||value.sessionFamily===previousFamily||value.replacesFamily!==previousFamily||value.user?.accountId!==before.user.accountId||typeof value.accessToken!=='string')throw new Error('Không nhận được phiên thay thế hợp lệ.')
      retiredFamilies.add(previousFamily);epoch++;accept(value);window.dispatchEvent(new Event('cinema:private-clear'))
      channel?.postMessage({type:'session-replaced',previousFamily,value})
    }catch(error){
      const ambiguous=!axios.isAxiosError(error)||!error.response||error.response.status>=500||error.response.status===401
      if(ambiguous&&generation===epoch){retiredFamilies.add(previousFamily);passwordResultUnknown();channel?.postMessage({type:'session-lost',previousFamily});throw new Error('Chưa thể xác nhận kết quả đổi mật khẩu. Phiên hiện tại đã kết thúc; hãy đăng nhập lại để kiểm tra. Không tự gửi lại thao tác.',{cause:error})}
      throw error
    }
  })
}
export async function startAccountGoogle(path:'/google/link'|'/password/reauth',currentPassword?:string){
  const result=await accountRequest<{authorizationPath:string}>(path,{currentPassword})
  if(result.authorizationPath!=='/oauth2/authorization/google')throw new Error('Chưa thể mở Google.')
  window.location.assign(new URL(result.authorizationPath,http.defaults.baseURL||window.location.origin).href)
}
export async function resetRequest<T>(path:string,body:unknown):Promise<T>{return (await post('/api/auth/password-reset'+path,body)).data}
export function resetCompleted(email:string){if(state.user?.email.toUpperCase()===email.trim().toUpperCase()){clear();channel?.postMessage({type:'logout'})}}

export function googleReturnOutcome(): 'complete' | 'cancelled' | 'failed' | null {
  if (!realAuth || window.location.pathname !== '/login') return null
  const result = new URLSearchParams(window.location.search).get('google')
  if (result === 'complete' || result === 'cancelled' || result === 'failed') return result
  try { if (sessionStorage.getItem('cinema.google.pending.v1') === 'true') return 'complete' } catch { /* no local grant */ }
  return null
}
export function settleGoogleReturnFailure() { if (state.status === 'restoring') clear('anonymous', state.googleHandoff === 'returning' ? 'returning' : undefined) }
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
    const generation = epoch
    state = { ...state, googleHandoff: 'leaving' }; emit()
    // Paint a neutral document before full-page navigation, including its browser snapshot.
    await new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
    if (generation !== epoch) throw new Error('Phiên đã thay đổi. Vui lòng bắt đầu đăng nhập lại.')
    window.location.assign(new URL('/oauth2/authorization/google', http.defaults.baseURL || window.location.origin).href)
  }).catch(error => {
    if (state.googleHandoff === 'leaving') { state = { ...state, googleHandoff: undefined }; emit() }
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
    clear('anonymous', state.googleHandoff === 'returning' ? 'returning' : undefined); channel?.postMessage({ type: 'google-reset' }); accept(response.data, true); channel?.postMessage({ type: 'session', value: response.data })
    try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* no credential persisted */ }
    if (marker) await post('/api/auth/google/finish').catch(() => { /* bounded server TTL also removes the transient grant */ })
    return loginDestination(response.data.user.role, target)
  }).finally(() => { googleCompletion = null })
  return googleCompletion
}
export async function cancelGoogle() {
  let ownFlow = false
  try { ownFlow = sessionStorage.getItem('cinema.google.pending.v1') === 'true' } catch { /* no local grant */ }
  if (!ownFlow) return
  try { sessionStorage.removeItem('cinema.google.pending.v1') } catch { /* memory is cleared below */ }
  return lock(async () => { if (state.status !== 'authenticated') clear('anonymous', state.googleHandoff === 'returning' ? 'returning' : undefined); await post('/api/auth/google/cancel') })
}

window.addEventListener('pageshow', event => {
  if (event.persisted && state.googleHandoff === 'leaving') {
    void cancelGoogle().catch(() => {}).finally(() => {
      if (state.googleHandoff === 'leaving') { state = { ...state, googleHandoff: undefined }; emit() }
    })
  }
})

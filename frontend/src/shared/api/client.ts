import axios from 'axios'
import { getAccessToken, getAuthEpoch, realAuth, refreshSession } from '../../features/auth/realSession'

export const apiClient = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL })
const origin = new URL(import.meta.env.VITE_API_BASE_URL || '/', window.location.origin).origin
apiClient.interceptors.request.use(config => {
  const target = new URL(config.url || '/', config.baseURL || window.location.origin)
  if (target.origin !== origin) { config.headers.delete('Authorization'); return config }
  if (realAuth && getAccessToken()) config.headers.set('Authorization', 'Bearer ' + getAccessToken())
  Object.assign(config, { authEpoch: getAuthEpoch() })
  return config
})
apiClient.interceptors.response.use(response => {
  const epoch = (response.config as { authEpoch?: number }).authEpoch
  if (epoch !== undefined && epoch !== getAuthEpoch()) return Promise.reject(new Error('Phiên đã thay đổi'))
  return response
}, async error => {
  const config = error.config
  if (!config || !realAuth || error.response?.status !== 401 || config.authRetried || config.authEpoch !== getAuthEpoch()) throw error
  const target = new URL(config.url || '/', config.baseURL || window.location.origin)
  if (target.origin !== origin || target.pathname.startsWith('/api/auth/')) throw error
  config.authRetried = true
  if (config.headers.Authorization === 'Bearer ' + getAccessToken()) await refreshSession(true)
  if (!getAccessToken()) throw error
  return apiClient(config)
})

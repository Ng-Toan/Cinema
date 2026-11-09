import { apiClient } from '../../shared/api/client'
import { authenticatedPost, getAuthEpoch, useAuth } from '../auth/realSession'
import { useQuery, type QueryClient } from '@tanstack/react-query'

export type Notice = { id: string; kind: string; title: string; content: string; targetType: string | null; targetReference: string | null; category: string; needsAction: boolean; createdAt: string; readAt: string | null }
export type NoticePage = { items: Notice[]; total: number; unread: number; throughId: string; page: number; size: number }
export type NoticeSummary = { unread: number; throughId: string }
export const noticeChannel = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('cinema.notifications.v1') : null
export function useNotificationIdentity() { const auth = useAuth(); return { auth, account: auth.status === 'authenticated' ? auth.user?.accountId : undefined, epoch: getAuthEpoch() } }
export function useNoticeSummary() {
  const { account, epoch } = useNotificationIdentity()
  return useQuery({ queryKey: ['notifications', account, epoch, 'summary'], enabled: !!account, gcTime: 0, retry: false, refetchInterval: 30000, queryFn: async ({ signal }) => (await apiClient.get<NoticeSummary>('/api/notifications/summary', { signal })).data })
}
export function useNoticePage(unread: boolean, group: string, page: number, size: number, enabled = true) {
  const { account, epoch } = useNotificationIdentity()
  return useQuery({ queryKey: ['notifications', account, epoch, 'list', unread, group, page, size], enabled: !!account && enabled, gcTime: 0, retry: false, refetchInterval: 30000, queryFn: async ({ signal }) => (await apiClient.get<NoticePage>('/api/notifications', { signal, params: { unread, group, page, size } })).data })
}
export async function refreshNotices(cache: QueryClient, account?: string) { await cache.invalidateQueries({ queryKey: ['notifications', account] }); noticeChannel?.postMessage({ account }) }
export async function readNotice(id: string) { return authenticatedPost<NoticeSummary>(`/api/notifications/${id}/read`, {}) }
export async function readAllNotices(throughId: string) { return authenticatedPost<NoticeSummary>('/api/notifications/read-all', { throughId }) }
export const noticeTime = (value: string) => new Date(value).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })
export const noticeError = (error: unknown) => (error as { response?: { data?: { message?: string } } })?.response?.data?.message || 'Chưa tải hoặc cập nhật được thông báo. Vui lòng thử lại.'
export function noticeTarget(notice: Notice, admin: boolean): string | null {
  const id = notice.targetReference
  if (!id || !/^[1-9]\d{0,18}$/.test(id)) return null
  if (admin) {
    const routes: Record<string, string> = { Booking: 'bookings', Payment: 'payments', Refund: 'refunds', Review: 'reviews' }
    return routes[notice.targetType || ''] ? `/admin/${routes[notice.targetType!]}?id=${id}` : null
  }
  if (notice.targetType === 'Booking') return `/orders/${id}`
  if (notice.targetType === 'Movie') return `/movies/${id}#audience-reviews`
  return null
}

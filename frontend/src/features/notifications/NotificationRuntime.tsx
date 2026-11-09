import { useEffect, useRef, useState } from 'react'
import { Client } from '@stomp/stompjs'
import { useQueryClient } from '@tanstack/react-query'
import { getAccessToken, realAuth, refreshSession } from '../auth/realSession'
import { apiClient } from '../../shared/api/client'
import { noticeChannel, useNotificationIdentity } from './notifications'
import './notifications.css'

export function NotificationRuntime() {
  const { account } = useNotificationIdentity(), token = getAccessToken(), cache = useQueryClient(), seen = useRef(new Set<string>()), [toast, setToast] = useState<string | null>(null)
  useEffect(() => {
    if (!realAuth || !account || !token) return
    seen.current.clear()
    let baseline: bigint | null = null, disposed = false, timer: ReturnType<typeof setTimeout> | undefined
    const update = () => { void cache.invalidateQueries({ queryKey: ['notifications', account] }) }
    const otherTab = (event: MessageEvent) => { if (event.data?.account === account) update() }
    noticeChannel?.addEventListener('message', otherTab)
    const url = new URL('/ws/seats', import.meta.env.VITE_API_BASE_URL || window.location.origin); url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    const socket = new Client({ brokerURL: url.href, reconnectDelay: 2500, debug: () => {}, beforeConnect: async () => { try { await refreshSession(); const access = getAccessToken(); if (!access) { void socket.deactivate(); return } socket.connectHeaders = { Authorization: 'Bearer ' + access } } catch { void socket.deactivate() } }, onConnect: () => {
      baseline = null; update()
      void apiClient.get<{ throughId: string }>('/api/notifications/summary').then(r => { if (!disposed && /^\d+$/.test(r.data.throughId)) baseline = BigInt(r.data.throughId) }).catch(() => {})
      socket.subscribe('/user/queue/notifications', message => {
        try {
          const event = JSON.parse(message.body)
          if (typeof event.eventId !== 'string' || !['new', 'read'].includes(event.type) || seen.current.has(event.eventId)) return
          seen.current.add(event.eventId); if (seen.current.size > 200) seen.current.delete(seen.current.values().next().value!)
          update()
          if (event.type === 'new' && baseline !== null && typeof event.notificationId === 'string' && /^\d+$/.test(event.notificationId) && BigInt(event.notificationId) > baseline) {
            baseline = BigInt(event.notificationId)
            if (!event.self) { setToast(account); clearTimeout(timer); timer = setTimeout(() => setToast(null), 3500) }
          }
        } catch { /* Ignore malformed frames; HTTP remains the source of truth. */ }
      })
    } })
    socket.activate()
    const refresh = setInterval(() => { void refreshSession().catch(() => {}) }, 30000)
    return () => { disposed = true; clearInterval(refresh); clearTimeout(timer); setToast(null); noticeChannel?.removeEventListener('message', otherTab); void socket.deactivate() }
  }, [account, token, cache])
  return account && toast === account ? <div className="notification-toast" role="status">Bạn có thông báo mới.</div> : null
}

import { RefreshButton } from '../admin/components/RefreshButton'
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { Bell } from 'lucide-react'
import { fireAlert } from '../../shared/ui/alerts'
import { realAuth } from '../auth/realSession'
import { NotificationsPage as DemoNotifications } from '../customer/AccountContentPages'
import { noticeError, noticeTarget, noticeTime, readAllNotices, readNotice, refreshNotices, useNoticePage, useNoticeSummary, useNotificationIdentity, type Notice } from './notifications'
import './notifications.css'

function useActions(admin: boolean) {
  const navigate = useNavigate(), cache = useQueryClient(), { account } = useNotificationIdentity(), [busy, setBusy] = useState(false), [error, setError] = useState(''), pending = useRef(false)
  async function open(notice: Notice) {
    if (pending.current) return false
    pending.current = true; setBusy(true); setError('')
    try {
      await readNotice(notice.id); await refreshNotices(cache, account)
      const target = noticeTarget(notice, admin)
      if (target) navigate(target)
      else await fireAlert({ icon: 'info', titleText: notice.title, text: notice.content, footer: undefined })
      return true
    } catch (e) { setError(noticeError(e)); return false } finally { pending.current = false; setBusy(false) }
  }
  async function all(throughId: string) {
    if (pending.current) return
    pending.current = true; setBusy(true); setError('')
    try { await readAllNotices(throughId); await refreshNotices(cache, account) } catch (e) { setError(noticeError(e)) } finally { pending.current = false; setBusy(false) }
  }
  return { open, all, busy, error }
}
function NoticeRows({ items, busy, open }: { items: Notice[]; busy: boolean; open: (n: Notice) => Promise<unknown> }) {
  return <ul className="notice-items">{items.map(n => <li key={n.id} className={n.readAt ? 'is-read' : 'is-unread'}><button disabled={busy} onClick={() => void open(n)}><span className="notice-dot" aria-label={n.readAt ? 'Đã đọc' : 'Chưa đọc'} /><span><strong>{n.title}</strong><span className="notice-content">{n.content}</span><time dateTime={n.createdAt} title={noticeTime(n.createdAt)}>{noticeTime(n.createdAt)}</time></span></button></li>)}</ul>
}
export function NotificationBell({ admin = false }: { admin?: boolean }) {
  const [open, setOpen] = useState(false), root = useRef<HTMLDivElement>(null), trigger = useRef<HTMLButtonElement>(null), panel = useRef<HTMLElement>(null)
  const summary = useNoticeSummary(), list = useNoticePage(false, 'ALL', 0, 5, open), action = useActions(admin), unread = summary.data?.unread ?? 0
  useEffect(() => {
    if (!open) return
    const outside = (event: PointerEvent) => { if (!root.current?.contains(event.target as Node)) setOpen(false) }
    const scroll = (event: Event) => { if (!(event.target instanceof Node) || !panel.current?.contains(event.target)) setOpen(false) }
    const escape = (event: KeyboardEvent) => { if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); setOpen(false); trigger.current?.focus() } }
    panel.current?.querySelector<HTMLElement>('button,a')?.focus()
    document.addEventListener('pointerdown', outside); document.addEventListener('keydown', escape)
    window.addEventListener('scroll', scroll, { capture: true, passive: true })
    return () => { document.removeEventListener('pointerdown', outside); document.removeEventListener('keydown', escape); window.removeEventListener('scroll', scroll, true) }
  }, [open])
  return <div className={'notification-center ' + (admin ? 'notice-admin' : 'notice-client')} ref={root}><button ref={trigger} className={admin ? 'icon-button notice-bell' : 'header-icon notice-bell'} type="button" aria-label={`Thông báo, ${unread} chưa đọc`} aria-haspopup="dialog" aria-expanded={open} onClick={() => setOpen(v => !v)}><Bell size={18} />{unread > 0 && <span className="notice-badge" aria-hidden="true">{unread >= 100 ? '99+' : unread}</span>}</button>
    {open && <section className="notice-dropdown" role="dialog" aria-label="Thông báo gần đây" ref={panel}><div className="notice-dropdown-heading"><h2>Thông báo</h2><button onClick={() => { setOpen(false); trigger.current?.focus() }}>Đóng</button></div>{action.error && <p role="alert">{action.error}</p>}{list.isPending ? <p role="status">Đang tải thông báo…</p> : list.isError ? <p role="alert">{noticeError(list.error)} <button onClick={() => void list.refetch()}>Thử lại</button></p> : list.data?.items.length ? <NoticeRows items={list.data.items} busy={action.busy} open={async n => { if (await action.open(n)) setOpen(false) }} /> : <p>Chưa có thông báo.</p>}<div className="notice-dropdown-actions"><button disabled={action.busy || !list.data?.unread} onClick={() => list.data && void action.all(list.data.throughId)}>Đánh dấu tất cả đã đọc</button><Link to={admin ? '/admin/notifications' : '/notifications'} onClick={() => setOpen(false)}>Xem tất cả</Link></div></section>}
  </div>
}
export function NotificationPage({ admin = false }: { admin?: boolean }) {
  const [unread, setUnread] = useState(false), [group, setGroup] = useState('ALL'), [page, setPage] = useState(0), list = useNoticePage(unread, group, page, 10), action = useActions(admin)
  if (list.data && page > 0 && page * 10 >= list.data.total) setPage(Math.max(0, Math.ceil(list.data.total / 10) - 1))
  return <section className={'notification-center notice-page ' + (admin ? 'notice-admin' : 'notice-client')}>{admin ? <div className="page-title"><h1>Thông báo</h1><RefreshButton busy={list.isFetching || action.busy} onRefresh={() => void list.refetch()} /></div> : <h1>Thông báo</h1>}<div className="notice-filters"><nav aria-label="Lọc thông báo">{[[false, 'Tất cả'], [true, 'Chưa đọc']].map(([value, label]) => <button key={String(value)} aria-current={unread === value ? 'page' : undefined} onClick={() => { setUnread(Boolean(value)); setPage(0) }}>{label}</button>)}</nav>{admin && <label>Nhóm thông báo<select aria-label="Nhóm thông báo" value={group} onChange={e => { setGroup(e.target.value); setPage(0) }}><option value="ALL">Tất cả nhóm</option><option value="TRANSACTIONS">Giao dịch</option><option value="REVIEWS">Đánh giá</option><option value="ACTION">Cần xử lý</option></select></label>}<button disabled={action.busy || !list.data?.unread} onClick={() => list.data && void action.all(list.data.throughId)}>Đánh dấu tất cả đã đọc</button></div>{!admin && <p className="notice-hint">Đã đọc chỉ ghi nhận bạn đã xem thông báo; trạng thái xử lý xem tại đối tượng liên quan.</p>}{action.error && <p role="alert">{action.error}</p>}{list.isPending ? <p role="status">Đang tải thông báo…</p> : list.isError ? <p role="alert">{noticeError(list.error)} <button onClick={() => void list.refetch()}>Thử lại</button></p> : <>{list.data.items.length ? <NoticeRows items={list.data.items} busy={action.busy} open={action.open} /> : <p>Chưa có thông báo phù hợp.</p>}<nav className="notice-pagination" aria-label="Phân trang thông báo"><button disabled={!page} onClick={() => setPage(p => p - 1)}>Trang trước</button><span>Trang {page + 1} · {list.data.total} thông báo · {list.data.unread} chưa đọc</span><button disabled={(page + 1) * list.data.size >= list.data.total} onClick={() => setPage(p => p + 1)}>Trang sau</button></nav></>}</section>
}
export default function ClientNotifications() { return realAuth ? <div className="customer-app"><main id="customer-main" className="customer-main"><p className="eyebrow">CINEMA / DÀNH CHO BẠN</p><NotificationPage /></main></div> : <DemoNotifications /> }

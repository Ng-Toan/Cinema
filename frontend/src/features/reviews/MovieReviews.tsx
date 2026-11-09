import { useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router-dom'
import { apiClient } from '../../shared/api/client'
import { authenticatedPost, useAuth } from '../auth/realSession'
import { confirmAction } from '../../shared/ui/alerts'
import { Avatar } from '../../shared/ui/Avatar'
import { reviewDate, reviewError, reviewTrim, type PublicReview, type ReviewPage, type Personal, type OwnReview } from './reviews'
import './reviews.css'

export function ReviewCard({ review }: { review: PublicReview }) {
  return <article className="review-card"><header><Avatar url={review.avatarUrl} /><strong>{review.author}</strong><span className="review-stars" aria-label={`${review.rating} trên 5 sao`}>{'★'.repeat(review.rating)}{'☆'.repeat(5 - review.rating)}</span></header><p className="review-comment">{review.comment}</p><small><time dateTime={review.createdAt}>{reviewDate(review.createdAt)}</time>{review.editedAt && <span> · Đã chỉnh sửa <time dateTime={review.editedAt}>{reviewDate(review.editedAt)}</time></span>}</small></article>
}
export default function MovieReviews({ movieId }: { movieId: string }) {
  const auth = useAuth(), location = useLocation(), client = useQueryClient(), [page, setPage] = useState(0)
  const signed = auth.status === 'authenticated', [error, setError] = useState(''), pending = useRef(false), [busy, setBusy] = useState(false)
  const list = useQuery({ queryKey: ['movie-reviews', movieId, page], queryFn: async ({ signal }) => (await apiClient.get<ReviewPage>(`/api/movies/${movieId}/reviews`, { params: { page, size: 6 }, signal })).data, retry: false, staleTime: 0, gcTime: 0 })
  const mine = useQuery({ queryKey: ['my-review', movieId, auth.user?.accountId], enabled: signed, queryFn: async ({ signal }) => (await apiClient.get<Personal>(`/api/movies/${movieId}/reviews/me`, { signal })).data, retry: false, staleTime: 0, gcTime: 0 })
  const own = signed ? mine.data?.own : null
  async function refresh() { setError(''); await Promise.all([client.invalidateQueries({ queryKey: ['movie-reviews', movieId] }), client.invalidateQueries({ queryKey: ['my-review', movieId] })]) }
  async function remove() {
    if (!own || pending.current || busy) return
    pending.current = true
    try {
      if (!await confirmAction('Xóa đánh giá của bạn?', 'Bạn có thể đánh giá lại nếu vẫn đủ điều kiện.', 'Xóa đánh giá')) return
      setBusy(true); await authenticatedPost(`/api/movies/${movieId}/reviews/${own.review.id}?version=${own.version}`, undefined, 'DELETE'); await refresh()
    } catch (e) { setError(reviewError(e)); await mine.refetch(); await list.refetch() } finally { setBusy(false); pending.current = false }
  }
  return <section className="cinema-reviews" aria-labelledby="audience-reviews"><div className="reviews-heading"><div><p className="eyebrow">GÓC NHÌN TỪ KHÁN GIẢ</p><h2 id="audience-reviews">Đánh giá từ khán giả</h2></div>{list.data && (list.data.summary.total ? <div className="review-score"><strong>{list.data.summary.average?.toFixed(1)}</strong><span>/ 5 · {list.data.summary.total} đánh giá</span></div> : <p>Chưa có đánh giá</p>)}</div>
    <div className="review-personal">{auth.status === 'restoring' ? <p role="status">Đang kiểm tra phiên…</p> : auth.status === 'network-error' ? <p>Chưa xác minh được phiên đăng nhập. Tải lại trang để thử tiếp.</p> : !signed ? <p><Link to={'/login?returnTo=' + encodeURIComponent(location.pathname + '#audience-reviews')}>Đăng nhập để đánh giá</Link></p> : mine.isPending ? <p role="status">Đang kiểm tra điều kiện đánh giá…</p> : mine.isError ? <p role="alert">{reviewError(mine.error)} <button onClick={() => void mine.refetch()}>Tải lại điều kiện</button></p> : <>
      {own && <div><h3>Đánh giá của bạn</h3><ReviewCard review={own.review} />{own.status === 'HIDDEN' && <p className="review-hidden">Đang bị ẩn · Lý do: {own.moderationReason || 'Chưa có lý do trong dữ liệu cũ.'}</p>}<button disabled={busy} onClick={() => void remove()}>Xóa đánh giá</button></div>}
      {mine.data?.eligibility === 'ELIGIBLE' ? <ReviewForm key={own ? own.review.id + '-' + own.version : 'new'} movieId={movieId} own={own || null} locked={busy} onBusyChange={setBusy} onSaved={refresh} /> : <p>{mine.data?.eligibility === 'WAITING_FOR_END' ? `Bạn có vé hợp lệ. Có thể đánh giá từ ${mine.data.eligibleAt ? reviewDate(mine.data.eligibleAt) : 'khi suất chiếu kết thúc'}.` : 'Cần mua vé, được xác nhận thanh toán và có vé hợp lệ; bạn có thể đánh giá sau khi suất chiếu kết thúc.'}{own && ' Bạn vẫn có thể xóa đánh giá của mình.'}</p>}
    </>}{error && <p role="alert">{error} <button onClick={() => void refresh()}>Tải lại đánh giá</button></p>}</div>
    {list.isPending ? <p role="status">Đang tải đánh giá…</p> : list.isError ? <p role="alert">Chưa tải được đánh giá. <button onClick={() => void list.refetch()}>Thử lại đánh giá</button></p> : <><div className="review-public-list">{list.data.items.filter(r => r.id !== own?.review.id).map(r => <ReviewCard key={r.id} review={r} />)}</div>{!list.data.summary.total && <p>Hãy chia sẻ cảm nhận đầu tiên khi bạn đủ điều kiện.</p>}<nav className="pagination" aria-label="Phân trang đánh giá"><button disabled={!page} onClick={() => setPage(p => p - 1)}>Trước</button><span>Trang {page + 1}/{Math.max(1, Math.ceil(list.data.summary.total / list.data.size))}</span><button disabled={(page + 1) * list.data.size >= list.data.summary.total} onClick={() => setPage(p => p + 1)}>Sau</button></nav></>}
  </section>
}
function ReviewForm({ movieId, own, locked, onBusyChange, onSaved }: { movieId: string; own: OwnReview | null; locked: boolean; onBusyChange: (busy: boolean) => void; onSaved: () => Promise<void> }) {
  const [editing, setEditing] = useState(!own), [rating, setRating] = useState(own?.review.rating || 0), [comment, setComment] = useState(own?.review.comment || ''), [busy, setBusy] = useState(false), [blocked, setBlocked] = useState(false), [error, setError] = useState(''), pending = useRef(false)
  const value = reviewTrim(comment), valid = rating >= 1 && rating <= 5 && value.length >= 10 && value.length <= 1000
  async function save() {
    if (!valid || pending.current || blocked || locked) return
    pending.current = true; setBusy(true); onBusyChange(true); setError('')
    try { await authenticatedPost(`/api/movies/${movieId}/reviews` + (own ? '/' + own.review.id : ''), { rating, comment: value, version: own?.version }, own ? 'PATCH' : 'POST'); setEditing(false); await onSaved() }
    catch (e) { setError(reviewError(e)); const status = (e as { response?: { status?: number } }).response?.status; if (!status || status >= 500 || status === 409) setBlocked(true) }
    finally { pending.current = false; setBusy(false); onBusyChange(false) }
  }
  if (!editing) return <button disabled={locked} onClick={() => setEditing(true)}>Sửa đánh giá</button>
  return <form className="review-form" onSubmit={e => { e.preventDefault(); void save() }}><fieldset disabled={busy || blocked || locked}><legend>{own ? 'Chỉnh sửa đánh giá' : 'Chia sẻ cảm nhận của bạn'}</legend><div className="review-rating" role="radiogroup" aria-label="Số sao đánh giá">{[1, 2, 3, 4, 5].map(n => <label key={n}><input type="radio" name="review-rating" value={n} checked={rating === n} onChange={() => setRating(n)} /><span>{n} ★</span></label>)}</div><label>Nhận xét<textarea aria-label="Nhận xét" required minLength={10} maxLength={1000} rows={5} value={comment} onChange={e => setComment(e.target.value)} /></label><small aria-live="polite">{value.length}/1.000 ký tự · tối thiểu 10 ký tự sau khi bỏ khoảng trắng đầu/cuối.</small>{own?.status === 'HIDDEN' && <p>Sửa nội dung không làm hiện lại bài đang bị ẩn.</p>}<button type="submit" disabled={!valid}>{busy ? 'Đang gửi…' : own ? 'Lưu đánh giá' : 'Gửi đánh giá'}</button>{own && <button type="button" onClick={() => setEditing(false)}>Hủy sửa</button>}</fieldset>{error && <p role="alert">{error}</p>}{blocked && <button type="button" onClick={() => window.location.reload()}>Tải lại trang để kiểm tra</button>}</form>
}

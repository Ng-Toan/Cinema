import { useSearchParams } from 'react-router-dom'
import { useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../shared/api/client'
import { authenticatedPost } from '../../auth/realSession'
import { fireAlert, confirmAction } from '../../../shared/ui/alerts'
import { RefreshButton, Sheet } from '../components/AdminUi.jsx'
import { reviewDate, reviewError, type AdminReview } from '../../reviews/reviews'
import { Avatar } from '../../../shared/ui/Avatar'
import './api-reviews.css'

export default function ApiReviews() {
  const client = useQueryClient(), [filters, setFilters] = useState({ keyword: '', status: '', page: 0, size: 10 }), [detail, setDetail] = useState<AdminReview | null>(null), [error, setError] = useState(''), [busy, setBusy] = useState(false), pending = useRef(false)
  const [params, setParams] = useSearchParams(), selectedId = params.get('id')
  useEffect(() => {
    if (!selectedId || !/^[1-9]\d{0,18}$/.test(selectedId)) return
    const abort = new AbortController()
    apiClient.get<AdminReview>('/api/admin/reviews/' + selectedId, { signal: abort.signal }).then(r => setDetail(r.data)).catch(e => { if (!abort.signal.aborted) setError(reviewError(e)) })
    return () => abort.abort()
  }, [selectedId])
  const list = useQuery({ queryKey: ['admin-reviews', filters], queryFn: async ({ signal }) => (await apiClient.get<{ items: AdminReview[]; total: number }>('/api/admin/reviews', { params: filters, signal })).data, retry: false })
  async function open(id: string) { try { setError(''); setDetail((await apiClient.get<AdminReview>('/api/admin/reviews/' + id)).data) } catch (e) { setError(reviewError(e)) } }
  async function moderate(value: AdminReview, hide: boolean) {
    if (pending.current) return
    pending.current = true
    try {
      let reason = ''
      if (hide) {
        const result = await fireAlert({ titleText: 'Ẩn đánh giá', input: 'textarea', inputLabel: 'Lý do ẩn (bắt buộc, tối đa 500 ký tự)', inputAttributes: { maxlength: '500' }, showCancelButton: true, confirmButtonText: 'Ẩn đánh giá', inputValidator: v => !v?.trim() ? 'Nhập lý do ẩn đánh giá.' : undefined })
        if (!result.isConfirmed) return
        reason = String(result.value).trim()
      } else if (!await confirmAction('Hiện lại đánh giá?', 'Đánh giá sẽ xuất hiện công khai và được tính vào điểm trung bình.', 'Hiện lại')) return
      setBusy(true); setError('')
      const updated = await authenticatedPost<AdminReview>('/api/admin/reviews/' + value.review.id, { status: hide ? 'HIDDEN' : 'VISIBLE', reason, version: value.version }, 'PATCH')
      setDetail(updated)
      await Promise.all([client.invalidateQueries({ queryKey: ['admin-reviews'] }), client.invalidateQueries({ queryKey: ['movie-reviews'] }), client.invalidateQueries({ queryKey: ['my-review'] })])
    } catch (e) { setError(reviewError(e)); setDetail(null); await list.refetch() } finally { pending.current = false; setBusy(false) }
  }
  return <section className="admin-reviews"><div className="page-title"><h1>Đánh giá phim</h1><RefreshButton busy={list.isFetching || busy} onRefresh={() => void list.refetch()} /></div><div className="review-admin-filters"><label>Tìm phim / người viết<input value={filters.keyword} onChange={e => setFilters(f => ({ ...f, keyword: e.target.value, page: 0 }))} /></label><label>Trạng thái<select value={filters.status} onChange={e => setFilters(f => ({ ...f, status: e.target.value, page: 0 }))}><option value="">Tất cả</option><option value="VISIBLE">Đang hiển thị</option><option value="HIDDEN">Đang ẩn</option></select></label></div>
    {error && <p role="alert">{error}</p>}{list.isPending ? <p role="status">Đang tải đánh giá…</p> : list.isError ? <p role="alert">{reviewError(list.error)} <button className="button" onClick={() => void list.refetch()}>Thử lại</button></p> : <><div className="table-scroll"><table><thead><tr><th>Phim</th><th>Người viết</th><th>Sao</th><th>Nhận xét</th><th>Trạng thái</th><th>Ngày đăng</th><th>Thao tác</th></tr></thead><tbody>{list.data.items.map(v => <tr key={v.review.id}><td>{v.movieTitle}</td><td>{v.review.author}</td><td>{v.review.rating}/5</td><td className="review-excerpt">{v.review.comment}</td><td>{v.status === 'HIDDEN' ? 'Đang ẩn' : 'Hiển thị'}</td><td>{reviewDate(v.review.createdAt)}</td><td><button className="button" disabled={busy} onClick={() => void open(v.review.id)}>Xem chi tiết</button></td></tr>)}</tbody></table>{!list.data.items.length && <p>Chưa có đánh giá phù hợp.</p>}</div><nav className="pagination" aria-label="Phân trang đánh giá Admin"><button className="button" disabled={!filters.page} onClick={() => setFilters(f => ({ ...f, page: f.page - 1 }))}>Trước</button><span>Trang {filters.page + 1} · {list.data.total} đánh giá</span><button className="button" disabled={(filters.page + 1) * filters.size >= list.data.total} onClick={() => setFilters(f => ({ ...f, page: f.page + 1 }))}>Sau</button></nav></>}
    {detail && <Sheet title="Chi tiết đánh giá" eyebrow="CINEMA / KIỂM DUYỆT" onClose={() => { if (!pending.current) { setDetail(null); setParams(p => { p.delete('id'); return p }) } }}><h3>{detail.movieTitle}</h3><p><Avatar url={detail.review.avatarUrl} /> {detail.review.author} · {detail.review.rating}/5 sao</p><p className="review-admin-comment">{detail.review.comment}</p><dl><dt>Ngày đăng</dt><dd>{reviewDate(detail.review.createdAt)}</dd><dt>Chỉnh sửa bởi khách</dt><dd>{detail.review.editedAt ? reviewDate(detail.review.editedAt) : 'Chưa chỉnh sửa'}</dd><dt>Trạng thái</dt><dd>{detail.status === 'HIDDEN' ? 'Đang ẩn' : 'Hiển thị'}</dd><dt>Lý do kiểm duyệt</dt><dd>{detail.moderationReason || '—'}</dd><dt>Người thực hiện gần nhất</dt><dd>{detail.moderator || '—'}</dd><dt>Thời điểm kiểm duyệt</dt><dd>{detail.moderatedAt ? reviewDate(detail.moderatedAt) : '—'}</dd></dl><button className="button primary" disabled={busy} onClick={() => void moderate(detail, detail.status !== 'HIDDEN')}>{busy ? 'Đang xử lý…' : detail.status === 'HIDDEN' ? 'Hiện lại đánh giá' : 'Ẩn đánh giá'}</button></Sheet>}
  </section>
}

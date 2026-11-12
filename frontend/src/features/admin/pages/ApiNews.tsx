import { useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../shared/api/client'
import { authenticatedPost } from '../../auth/realSession'
import { confirmAction } from '../../../shared/ui/alerts'
import { Sheet, Badge, RefreshButton } from '../components/AdminUi.jsx'
import { adminMoviesApi } from '../services/adminMoviesApi'
import { MovieImage } from './ApiMovies.jsx'
import { NewsContent } from '../../news/NewsContent'
import { newsCategories, newsDate, type NewsDetail, type NewsPage, type NewsCard } from '../../news/news'
import './api-news.css'

const blank = { title: '', slug: '', category: 'MOVIES', summary: '', imageKey: '', content: '', status: 'DRAFT', featured: false, version: '' }
type Form = typeof blank
const formData = (detail: NewsDetail | null): Form => detail ? {
  title: detail.article.title, slug: detail.article.slug, category: detail.article.category, summary: detail.article.summary,
  status: detail.article.status, featured: detail.article.featured, version: detail.article.version,
  imageKey: detail.imageKey || '', content: detail.content,
} : { ...blank }
const message = (error: unknown) => (error as { response?: { data?: { message?: string } } })?.response?.data?.message || 'Chưa thể xác nhận kết quả. Tải lại trước khi thử tiếp.'
export default function ApiNews() {
  const client = useQueryClient()
  const [filters, setFilters] = useState({ keyword: '', category: '', status: '', page: 0, size: 10 })
  const [editor, setEditor] = useState<NewsDetail | 'new' | null>(null)
  const [error, setError] = useState('')
  const query = useQuery({ queryKey: ['admin-news', filters], queryFn: async ({ signal }) => (await apiClient.get<NewsPage>('/api/admin/news', { params: filters, signal })).data })
  async function open(id: string) { try { setError(''); setEditor((await apiClient.get<NewsDetail>('/api/admin/news/' + id)).data) } catch (e) { setError(message(e)) } }
  async function changed() { setEditor(null); await Promise.all([client.invalidateQueries({ queryKey: ['admin-news'] }), client.invalidateQueries({ queryKey: ['news'] }), client.invalidateQueries({ queryKey: ['news-article'] })]) }
  const filter = (name: string, value: string) => setFilters(current => ({ ...current, [name]: value, page: 0 }))
  return <section className="admin-news"><div className="page-title"><h1>Tin tức</h1><div className="page-title-tools"><button className="button primary" onClick={() => setEditor('new')}>Tạo bài viết</button><RefreshButton busy={query.isFetching} onRefresh={() => void query.refetch()} /></div></div>
    <div className="news-admin-filters"><label>Tìm tiêu đề<input value={filters.keyword} onChange={e => filter('keyword', e.target.value)} /></label><label>Danh mục<select value={filters.category} onChange={e => filter('category', e.target.value)}><option value="">Tất cả</option>{Object.entries(newsCategories).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label><label>Trạng thái<select value={filters.status} onChange={e => filter('status', e.target.value)}><option value="">Tất cả</option><option value="DRAFT">Nháp</option><option value="PUBLISHED">Công bố</option><option value="HIDDEN">Ẩn</option></select></label></div>
    {error && <p role="alert">{error}</p>}{query.isPending ? <p role="status">Đang tải bài viết…</p> : query.isError ? <p role="alert">{message(query.error)} <button onClick={() => void query.refetch()}>Thử lại</button></p> : <>
      <div className="table-scroll"><table><thead><tr><th>Bài viết</th><th>Danh mục</th><th>Trạng thái</th><th>Công bố lần đầu</th><th>Thao tác</th></tr></thead><tbody>{query.data.items.map((a: NewsCard) => <tr key={a.id}><td><div className="news-admin-article"><NewsThumbnail url={a.imageUrl} /><div className="news-admin-title"><strong>{a.title}</strong>{a.featured && <small> · Nổi bật</small>}<small className="muted-text">/{a.slug}</small></div></div></td><td>{newsCategories[a.category]}</td><td><Badge value={a.status} /></td><td>{newsDate(a.publishedAt)}</td><td><button className="button" onClick={() => void open(a.id)}>Xem / sửa</button></td></tr>)}</tbody></table>{!query.data.items.length && <p>Chưa có bài phù hợp.</p>}</div>
      <nav className="pagination" aria-label="Phân trang tin Admin"><button className="button" disabled={!filters.page} onClick={() => setFilters(q => ({ ...q, page: q.page - 1 }))}>Trước</button><span>Trang {filters.page + 1} · {query.data.total} bài</span><button className="button" disabled={(filters.page + 1) * filters.size >= query.data.total} onClick={() => setFilters(q => ({ ...q, page: q.page + 1 }))}>Sau</button></nav>
    </>}{editor && <Editor key={editor === 'new' ? 'new' : editor.article.id + '-' + editor.article.version} detail={editor === 'new' ? null : editor} onClose={() => setEditor(null)} onChanged={() => void changed()} />}
  </section>
}
function NewsThumbnail({ url }: { url: string | null }) {
  const [failed, setFailed] = useState<string | null>(null)
  const source = url?.replace(/^\/api\/movie-assets\//, '/api/admin/movie-assets/') || null
  const placeholder = <span>Chưa có ảnh</span>
  return <div className="news-admin-thumbnail" aria-hidden="true">{source && failed !== source ? <MovieImage url={source} fallback={placeholder} onError={() => setFailed(source)} /> : placeholder}</div>
}
function Editor({ detail, onClose, onChanged }: { detail: NewsDetail | null; onClose: () => void; onChanged: () => void }) {
  const [form, setForm] = useState<Form>(() => formData(detail))
  const [busy, setBusy] = useState(false), [error, setError] = useState(''), [blocked, setBlocked] = useState(false), [preview, setPreview] = useState(false)
  const content = useRef<HTMLTextAreaElement>(null), pending = useRef(false)
  const field = (name: string, value: string | boolean) => setForm(current => ({ ...current, [name]: value }))
  async function close() {
    if (busy || pending.current) return
    if (JSON.stringify(form) !== JSON.stringify(formData(detail)) && !await confirmAction('Bỏ thay đổi bài viết?', 'Nội dung chưa lưu sẽ không được giữ.', 'Bỏ thay đổi')) return
    onClose()
  }
  function mark(before: string, after = '') {
    const element = content.current
    if (!element) return
    const start = element.selectionStart, end = element.selectionEnd
    field('content', form.content.slice(0, start) + before + form.content.slice(start, end) + after + form.content.slice(end))
    element.focus()
  }
  async function save() {
    if (pending.current || blocked) return
    pending.current = true
    try {
      if (!await confirmAction('Lưu bài viết?', form.status === 'PUBLISHED' ? 'Bài công bố sẽ hiển thị trên website.' : 'Lưu trạng thái hiện tại của bài viết.', 'Lưu bài')) return
      setBusy(true); setError('')
      await authenticatedPost('/api/admin/news' + (detail ? '/' + detail.article.id : ''), form, detail ? 'PATCH' : 'POST')
      onChanged()
    } catch (e) { setError(message(e)); const response = (e as { response?: { status?: number; data?: { code?: string } } }).response; if (!response?.status || response.status >= 500 || response.data?.code === 'news_changed') setBlocked(true) }
    finally { pending.current = false; setBusy(false) }
  }
  async function remove() {
    if (!detail || pending.current || blocked) return
    if (!await confirmAction('Xóa bài nháp?', detail.article.title, 'Xóa bài')) return
    pending.current = true; setBusy(true)
    try { await authenticatedPost('/api/admin/news/' + detail.article.id + '?version=' + detail.article.version, undefined, 'DELETE'); onChanged() }
    catch (e) { setError(message(e)); setBlocked(true) } finally { pending.current = false; setBusy(false) }
  }
  async function upload(file?: File) {
    if (!file || busy) return
    setBusy(true); setError('')
    try { const result = await adminMoviesApi.upload(file); field('imageKey', result.key) } catch (e) { setError(message(e)) } finally { setBusy(false) }
  }
  const original = detail?.article.status
  const imageUrl = form.imageKey.startsWith('seed:') ? '/api/news-assets/' + form.imageKey.slice(5) : form.imageKey ? '/api/admin/movie-assets/' + form.imageKey : null
  return <Sheet title={detail ? 'Chỉnh sửa bài viết' : 'Tạo bài viết'} onClose={() => void close()} wide eyebrow="CINEMA / TIN TỨC"><form className="news-admin-form" onSubmit={e => { e.preventDefault(); void save() }}>
    <fieldset disabled={busy || blocked}><label>Tiêu đề<input required maxLength={200} value={form.title} onChange={e => field('title', e.target.value)} /></label>
      <label>Slug<input required maxLength={160} pattern="[a-z0-9]+(-[a-z0-9]+)*" value={form.slug} onChange={e => field('slug', e.target.value)} /><small>Nhập đường dẫn duy nhất; giữ nguyên khi đổi tiêu đề nếu không chủ động sửa.</small></label>
      <label>Danh mục<select value={form.category} onChange={e => field('category', e.target.value)}>{Object.entries(newsCategories).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
      <label>Mô tả ngắn<textarea required maxLength={500} value={form.summary} onChange={e => field('summary', e.target.value)} /></label>
      <label>Ảnh bìa JPEG/PNG<input type="file" accept="image/jpeg,image/png" onChange={e => void upload(e.target.files?.[0])} /></label>{imageUrl && <div className="news-admin-cover"><MovieImage url={imageUrl} /></div>}
      <label>Nội dung<textarea ref={content} className="news-editor-input" required maxLength={60000} value={form.content} onChange={e => field('content', e.target.value)} /></label>
      <div className="news-editor-tools" aria-label="Định dạng nội dung"><button type="button" onClick={() => mark('\n\n## ')}>Đề mục</button><button type="button" onClick={() => mark('**', '**')}>In đậm</button><button type="button" onClick={() => mark('\n\n- ')}>Danh sách</button><button type="button" onClick={() => mark('[', '](https://example.com)')}>Liên kết</button><button type="button" onClick={() => setPreview(v => !v)}>{preview ? 'Ẩn xem trước' : 'Xem trước'}</button></div><small>Markdown cơ bản: đoạn cách nhau một dòng trống. Không nhập HTML. Liên kết dùng HTTP/HTTPS hoặc đường dẫn nội bộ.</small>
      <label>Trạng thái<select aria-label="Trạng thái bài viết" value={form.status} onChange={e => field('status', e.target.value)}>{(!original || original === 'DRAFT') && <option value="DRAFT">Nháp</option>}<option value="PUBLISHED">Công bố</option>{original && original !== 'DRAFT' && <option value="HIDDEN">Ẩn</option>}</select></label>
      <label className="news-featured-toggle"><input type="checkbox" checked={form.featured} onChange={e => field('featured', e.target.checked)} />Bài nổi bật (thay bài nổi bật hiện tại)</label>
      <button className="button primary" type="submit">Lưu bài viết</button>
    </fieldset>{preview && <section className="news-admin-preview"><h2>{form.title}</h2><NewsContent content={form.content} /></section>}
    {error && <p role="alert">{error}</p>}{blocked && <p>Đóng bảng và tải lại bài để xác minh kết quả trước khi thao tác tiếp.</p>}
    {detail?.article.status === 'DRAFT' && !detail.article.publishedAt && <button type="button" className="button" disabled={busy || blocked} onClick={() => void remove()}>Xóa bản nháp</button>}
  </form></Sheet>
}

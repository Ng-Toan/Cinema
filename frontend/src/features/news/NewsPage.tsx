import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { CalendarDays, ArrowLeft, ArrowRight } from 'lucide-react'
import axios from 'axios'
import { apiClient } from '../../shared/api/client'
import { MoviePoster } from '../movies/MoviePoster'
import { newsCategories, newsDate, newsImage, type NewsCard, type NewsPage as Page, type NewsDetail } from './news'
import { NewsContent } from './NewsContent'
import './news.css'

function Card({ article, featured = false }: { article: NewsCard; featured?: boolean }) {
  return <article className={'news-item' + (featured ? ' news-feature' : '')}>
    <Link className="news-item-image" to={'/news/' + article.slug} aria-label={article.title}><MoviePoster src={newsImage(article.imageUrl)} alt={'Ảnh bìa ' + article.title} loading="lazy" /></Link>
    <div className="news-item-copy"><span className="news-category">{newsCategories[article.category]}</span><h2><Link to={'/news/' + article.slug}>{article.title}</Link></h2>
      {!featured && <p>{article.summary}</p>}<time dateTime={article.publishedAt || undefined}>{newsDate(article.publishedAt)}</time></div>
  </article>
}
export default function NewsPage() {
  const { articleId } = useParams()
  return <main className="news-app">{articleId ? <Detail slug={articleId} /> : <List />}</main>
}
function List() {
  const [params, setParams] = useSearchParams()
  const category = Object.hasOwn(newsCategories, params.get('category') || '') ? params.get('category')! : ''
  const raw = Number(params.get('page') || 0), page = Number.isInteger(raw) && raw >= 0 && raw <= 1000000 ? raw : 0
  const query = useQuery({ queryKey: ['news', category, page], gcTime: 0, queryFn: async ({ signal }) => (await apiClient.get<Page>('/api/news', { signal, params: { category, page, size: 6 } })).data })
  return <><header className="news-heading"><p>CINEMA / TIN TỨC</p><h1>Chuyện màn ảnh</h1><p>Câu chuyện điện ảnh, góc nhìn hậu trường và những cuộc hẹn tại Cinema.</p></header>
    <nav className="news-tabs" aria-label="Danh mục tin tức">{Object.entries({ '': 'Tất cả', ...newsCategories }).map(([key, label]) => <button key={key} aria-current={category === key ? 'page' : undefined} onClick={() => setParams({ category: key, page: '0' })}>{label}</button>)}</nav>
    {query.isPending ? <p role="status">Đang tải tin tức…</p> : query.isError ? <p role="alert">Không tải được tin tức. <button onClick={() => void query.refetch()}>Thử lại</button></p> : <>
      {!!query.data.featured.length && <section className="news-spotlight" aria-label="Tin nổi bật">{query.data.featured.map(article => <Card key={article.id} article={article} featured />)}</section>}
      <section aria-labelledby="latest-news"><h2 id="latest-news" className="news-section-heading">Bài viết mới</h2>{query.data.items.length ? <div className="news-grid-api">{query.data.items.map(article => <Card key={article.id} article={article} />)}</div> : <p>{query.data.featured.length ? 'Các bài viết trong mục này đã được giới thiệu ở trên.' : 'Chưa có bài viết trong mục này.'}</p>}</section>
      {query.data.total > 0 && <nav className="news-pagination" aria-label="Phân trang tin tức"><button disabled={page === 0} onClick={() => setParams({ category, page: String(page - 1) })}>Trang trước</button><span>Trang {page + 1} / {Math.max(1, Math.ceil(query.data.total / query.data.size))}</span><button disabled={(page + 1) * query.data.size >= query.data.total} onClick={() => setParams({ category, page: String(page + 1) })}>Trang sau</button></nav>}
    </>}
  </>
}
function Detail({ slug }: { slug: string }) {
  const query = useQuery({ queryKey: ['news-article', slug], gcTime: 0, retry: false, queryFn: async ({ signal }) => (await apiClient.get<NewsDetail>('/api/news/' + encodeURIComponent(slug), { signal })).data })
  if (query.isPending) return <p role="status">Đang tải bài viết…</p>
  if (query.isError) return <section><h1>{axios.isAxiosError(query.error) && query.error.response?.status === 404 ? 'Bài viết không tồn tại hoặc chưa công bố' : 'Không tải được bài viết'}</h1><button onClick={() => void query.refetch()}>Thử lại</button> <Link to="/news">Về Tin tức</Link></section>
  const { article, content, related } = query.data
  return <><article className="news-reading"><nav aria-label="Đường dẫn bài viết"><Link to="/news">Tin tức</Link><span> / </span><Link to={'/news?category=' + article.category}>{newsCategories[article.category]}</Link></nav>
    <h1>{article.title}</h1><p className="news-lead">{article.summary}</p><time className="news-detail-date" dateTime={article.publishedAt || undefined}><CalendarDays size={15} aria-hidden="true" />{newsDate(article.publishedAt)}</time>
    <div className="news-cover"><MoviePoster src={newsImage(article.imageUrl)} alt={'Ảnh bìa ' + article.title} /></div><NewsContent content={content} />
    <Link className="news-back" to="/news"><ArrowLeft size={17} aria-hidden="true" />Quay lại Tin tức</Link><Link className="news-schedule" to="/showtimes">Tìm một suất chiếu cho bạn <ArrowRight size={18} aria-hidden="true" /></Link>
    </article>{related.length > 0 && <section aria-labelledby="related-news"><h2 id="related-news" className="news-section-heading">Có thể bạn quan tâm</h2><div className="news-grid-api">{related.map(item => <Card key={item.id} article={item} />)}</div></section>}</>
}

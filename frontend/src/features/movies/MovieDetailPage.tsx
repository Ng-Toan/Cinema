import './movie-detail-hero.css'
import { MoviePoster } from './MoviePoster'
import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useLocation, useParams } from 'react-router-dom'
import { CalendarDays, Clock3, Play, Star } from 'lucide-react'
import { catalogueApi } from './catalogueApi'
import { catalogueSource as dataSource } from './catalogueSource'
import { ShowtimePicker } from './ShowtimePicker'
import { Dialog } from '../../shared/ui/Dialog'
import MovieReviews from '../reviews/MovieReviews'

export default function MovieDetailPage() {
  const { movieId = '' } = useParams(), location = useLocation()

  const movie = useQuery({ queryKey: ['movie', dataSource, movieId], queryFn: ({ signal }) => catalogueApi.detail(movieId, signal), retry: false, staleTime: 0, gcTime: 0 })
  const [trailer, setTrailer] = useState(false)
  const data = movie.data
  useEffect(() => {
    if (!data || !['#showtimes', '#audience-reviews'].includes(location.hash)) return
    const frame = requestAnimationFrame(() => document.getElementById(location.hash.slice(1))?.scrollIntoView())
    return () => cancelAnimationFrame(frame)
  }, [data, location.hash])
  return <div className="movie-page">
    <main className="movie-detail">
      {movie.isPending ? <section key="loading" className="movie-loading" role="status"><div className="skeleton poster-skeleton" /><div><div className="skeleton line-skeleton" /><h1>Đang mở câu chuyện…</h1><p>Đang tải thông tin và lịch chiếu.</p></div></section> : movie.isError || !data ? <section className="movie-error"><p className="eyebrow">CINEMA</p><h1>Chưa thể mở bộ phim này</h1><p role="alert">{movie.error instanceof Error ? movie.error.message : 'Phim không tồn tại.'}</p><button onClick={() => void movie.refetch()}>Thử lại</button> <Link to="/#films">Khám phá phim khác</Link></section> : <>
        <section key={'intro-' + data.id} className="movie-intro movie-hero">
          <HeroBackdrop src={data.backdropUrl} />
          <div className="movie-poster"><MoviePoster src={data.posterUrl} alt={`Poster ${data.title}`} width="360" height="500" /><span>{data.status === 'now' ? 'Đang chiếu' : data.status === 'soon' ? 'Sắp chiếu' : 'Chưa có lịch chiếu'}</span></div>
          <div className="movie-copy"><Link className="back-to-films" to="/#films">← Khám phá phim</Link><p className="eyebrow">CINEMA PRESENTS</p><h1>{data.title}</h1><p className="movie-tagline">{data.tagline}</p>
            <div className="movie-facts"><span className="age-chip">{data.ageRating}</span><span><Clock3 size={16} />{data.durationMinutes} phút</span><span><CalendarDays size={16} />{new Date(data.releaseDate + 'T12:00:00').toLocaleDateString('vi-VN')}</span></div>
            {data.director && <p>Đạo diễn: {data.director}</p>}{data.country && <p>Quốc gia: {data.country}</p>}<p className="genre-line">{data.genres.join(' · ')}<br />{data.language}</p><p className="movie-description">{data.description}</p>
            <div className="movie-actions"><a className="button-primary" href="#showtimes">Xem lịch chiếu</a>{data.trailerUrl || data.trailerVideoId ? <button className="trailer-button" onClick={() => setTrailer(true)}><Play size={17} /> Xem trailer</button> : <span className="muted">Trailer sẽ được cập nhật.</span>}</div>
            {dataSource === 'mock' && <p className="movie-demo-caption">Thông tin và lịch chiếu minh họa cho bản demo giao diện.</p>}
          </div>
        </section>
        <div className="movie-content-grid"><section className="movie-schedule" id="showtimes"><p className="eyebrow">BUỔI HẸN CỦA BẠN</p><h2>Chọn một suất chiếu</h2><p className="muted">Giờ chiếu theo giờ Việt Nam · Chọn ngày để xem các suất.</p><ShowtimePicker key={data.id} movieId={data.id} /></section>
          <aside className="movie-side-note"><span className="section-number">01 / CINEMA</span><h3>Màn ảnh lớn.<br />Cảm xúc trọn vẹn.</h3><p>Tìm một giờ chiếu vừa ý và dành buổi tối cho câu chuyện bạn yêu thích.</p>{dataSource === 'mock' && <p className="hint">Chọn suất để khám phá sơ đồ ghế và đặt vé demo. Không có giao dịch thật.</p>}</aside></div>
        {dataSource === 'mock' ? <Reviews key={'reviews-' + data.id} movieId={data.id} /> : <MovieReviews key={'reviews-' + data.id} movieId={data.id} />}
        {trailer && data.trailerVideoId && <Dialog title={'Trailer · '+data.title} onClose={()=>setTrailer(false)} className="trailer-dialog"><iframe title={'Trailer '+data.title} src={'https://www.youtube-nocookie.com/embed/'+data.trailerVideoId+'?autoplay=1'} allow="autoplay; encrypted-media; fullscreen" allowFullScreen style={{width:'100%',aspectRatio:'16/9',border:0}}/></Dialog>}
        {trailer && data.trailerUrl && <Trailer title={data.title} src={data.trailerUrl} onClose={() => setTrailer(false)} />}
      </>}
    </main>
  </div>
}
function HeroBackdrop({ src }: { src?: string }) {
  const [failed, setFailed] = useState<string>()
  return src && failed !== src ? <img className="movie-hero-backdrop" src={src} alt="" aria-hidden="true" onError={() => setFailed(src)} /> : null
}
function Trailer({ title, src, onClose }: { title: string; src: string; onClose: () => void }) {
  const video = useRef<HTMLVideoElement>(null), [error, setError] = useState(false)
  useEffect(() => { const player = video.current; return () => player?.pause() }, [])
  const safe = src.startsWith('/') && !src.startsWith('//') || /^https:\/\//.test(src)
  return <Dialog title={`Trailer · ${title}`} onClose={onClose} className="trailer-dialog">{safe && !error ? <video ref={video} controls autoPlay playsInline preload="metadata" src={src} onError={() => setError(true)} /> : <p role="alert">Không phát được trailer. Vui lòng thử lại sau.</p>}</Dialog>
}
function Reviews({ movieId }: { movieId: string }) {
  const [page, setPage] = useState(1)
  const query = useQuery({ queryKey: ['reviews', dataSource, movieId, page], queryFn: ({ signal }) => catalogueApi.reviews(movieId, page, signal), retry: false, staleTime: 60000 })
  const data = query.data
  return <section className="movie-reviews"><div className="reviews-heading"><div><p className="eyebrow">SAU KHI ĐÈN RẠP SÁNG</p><h2>Khán giả nói gì?</h2></div>{data && data.total > 0 && <div className="rating-summary"><Star size={24} fill="currentColor" /><strong>{data.average.toFixed(1)}</strong><span>/ 5 · {data.total} đánh giá</span></div>}</div>
    {dataSource === 'mock' && <p className="hint">Nhận xét minh họa. Bản demo không xác minh vé hoặc gửi đánh giá thật.</p>}
    {query.isPending ? <p role="status">Đang tải đánh giá…</p> : query.isError ? <div role="alert"><p>Chưa tải được đánh giá.</p><button onClick={() => void query.refetch()}>Thử lại đánh giá</button></div> : !data?.items.length ? <p role="status">Chưa có đánh giá nào cho bộ phim này.</p> : <>
      <div className="review-list">{data.items.map(review => <article key={review.id}><div className="review-byline"><strong>{review.author}</strong><span aria-label={`${review.rating} trên 5 sao`}><Star size={14} fill="currentColor" /> {review.rating}/5</span></div><p>{review.text}</p><time dateTime={review.createdAt}>{new Date(review.createdAt + 'T12:00:00').toLocaleDateString('vi-VN')}</time></article>)}</div>
      <nav className="pagination" aria-label="Phân trang đánh giá"><button disabled={page <= 1} onClick={() => setPage(page - 1)}>Trước</button><span aria-live="polite">Trang {page}/{data.pages}</span><button disabled={page >= data.pages} onClick={() => setPage(page + 1)}>Sau</button></nav>
    </>}
  </section>
}

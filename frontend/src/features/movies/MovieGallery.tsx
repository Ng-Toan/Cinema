import { z } from 'zod'
import { decodeCatalogue } from './catalogueContract'
import { MoviePoster } from './MoviePoster'
import { catalogueSource } from './catalogueSource'
import { apiClient } from '../../shared/api/client'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { catalogueApi, movieQueryKey } from './catalogueApi'

export function MovieGallery() {
  const [genre,setGenre] = useState('')
  const genres = useQuery({queryKey:['public-genres'],queryFn:async({signal})=>decodeCatalogue(z.array(z.object({id:z.string().regex(/^[1-9][0-9]*$/),name:z.string()})),(await apiClient.get('/api/genres',{signal})).data),enabled:catalogueSource==='api',retry:false,staleTime:0,gcTime:0})
  const [status, setStatus] = useState<'now' | 'soon'>('now')
  const query = useQuery({ queryKey: [...movieQueryKey(status),genre], queryFn: ({ signal }) => catalogueApi.list(status, signal, genre), retry: false, staleTime: 0, gcTime: 0 })
  const movies = query.data || []
  const copies = movies.length <= 2 || movies.length > 8 ? [0] : movies.length <= 4 ? [0, 1, 2] : [0, 1]
  return <section id="films" className={`films ${!query.isPending && movies.length <= 2 ? 'gallery-compact' : ''}`}><div className="films-inner">
    <div className="section-head"><div><p className="eyebrow">HẸN NHAU Ở RẠP</p><h2>Hẹn bạn ở <em>rạp.</em></h2></div>
      <div className="film-filters" aria-label="Trạng thái phim">
        <button className={status === 'now' ? 'active' : ''} aria-pressed={status === 'now'} onClick={() => setStatus('now')}>Đang chiếu</button>
        <button className={status === 'soon' ? 'active' : ''} aria-pressed={status === 'soon'} onClick={() => setStatus('soon')}>Sắp chiếu</button>
        {catalogueSource==='api' && <label>Thể loại<select aria-label="Lọc thể loại phim" value={genre} onChange={e=>setGenre(e.target.value)}><option value="">Tất cả</option>{genres.data?.map(g=><option key={g.id} value={g.id}>{g.name}</option>)}</select></label>}
        <button id="galleryMotion" type="button" aria-label="Tạm dừng chuyển động dải phim" aria-pressed="false">Ⅱ</button>
        <button id="prev" aria-label="Phim trước" disabled={movies.length <= 2}>←</button><button id="next" aria-label="Phim tiếp" disabled={movies.length <= 2}>→</button>
      </div>
    </div>
    {catalogueSource==='api' && genres.isError && <p role="alert">Không tải được thể loại. <button onClick={()=>void genres.refetch()}>Thử lại thể loại</button></p>}
    <div className="poster-window"><div className="poster-track" id="posterTrack">{copies.flatMap(copy => movies.map(movie => <Link key={`${copy}:${movie.id}`} className="poster" to={`/movies/${movie.id}`} aria-label={`Xem phim ${movie.title}`}
      data-gallery-copy={copy || undefined} hidden={copy > 0} aria-hidden={copy > 0 || undefined} tabIndex={copy > 0 ? -1 : undefined}>
      <div className="poster-surface"><div className="poster-art"><MoviePoster src={movie.posterUrl} alt={`Poster ${movie.title}`} width="360" height="500" decoding="async" loading="lazy" /><span className="age">{movie.ageRating}</span><strong>{movie.title}</strong></div><div className="poster-meta"><span>{movie.genres.join(' · ')}</span><span>{movie.status === 'soon' ? 'SẮP CHIẾU' : 'XEM LỊCH CHIẾU ↗'}</span></div></div>
    </Link>))}</div>
      {(!movies.length || query.isError) && <div className="catalogue-state" role="status" aria-live="polite">
        {query.isPending ? <p>Đang tải phim…</p> : query.isError ? <><h3>Chưa thể tải danh sách phim</h3><p>{query.error.message}</p><button onClick={() => void query.refetch()} disabled={query.isFetching}>{query.isFetching ? 'Đang thử lại…' : 'Thử lại'}</button></> : <p>Chưa có phim được công bố.</p>}
      </div>}
    </div>
    <div className="film-foot"><span>CHỌN MỘT BỘ PHIM. BẮT ĐẦU MỘT CHUYẾN ĐI.</span><a href="#booking">Tìm suất chiếu của bạn ↗</a></div>
  </div></section>
}

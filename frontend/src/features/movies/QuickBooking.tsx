import { MoviePoster } from './MoviePoster'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { catalogueApi } from './catalogueApi'
import { catalogueSource as dataSource } from './catalogueSource'
import { Dialog } from '../../shared/ui/Dialog'
import { ShowtimePicker } from './ShowtimePicker'
export function QuickBooking({ onClose }: { onClose: () => void }) {
  const [params, setParams] = useSearchParams()
  const query = useQuery({ queryKey: ['quick-movies', dataSource], queryFn: async ({ signal }) => dataSource === 'api' ? catalogueApi.list('all',signal) : [...await catalogueApi.list('now', signal), ...await catalogueApi.list('soon', signal)], retry: false, staleTime: 0, gcTime: 0 })
  const movieId = params.get('movieId') || query.data?.[0]?.id || ''
  const movie = query.data?.find(movie => movie.id === movieId)
  return <Dialog title="Chọn suất chiếu" onClose={onClose} className="quick-booking">
    <p className="muted">Chọn phim, ngày và giờ cho buổi hẹn của bạn.</p>
    {query.isPending ? <p role="status">Đang tải phim…</p> : query.isError ? <div role="alert"><p>Không tải được danh sách phim.</p><button onClick={() => void query.refetch()}>Thử lại</button></div> : !query.data.length ? <p role="status">Chưa có phim được công bố.</p> : <>
      <label htmlFor="quick-movie">Phim bạn muốn xem</label><select id="quick-movie" value={movieId} onChange={event => { const next = new URLSearchParams(params); next.set('movieId', event.target.value); next.delete('date'); next.delete('showtimeId'); next.delete('stage'); setParams(next, { replace: true }) }}>{query.data.map(movie => <option value={movie.id} key={movie.id}>{movie.title}{movie.status === 'soon' ? ' · Sắp chiếu' : ''}</option>)}</select>
      {movie ? <><Link className="quick-movie-link" to={`/movies/${movie.id}`} onClick={onClose}><MoviePoster src={movie.posterUrl} alt="" /><span><strong>{movie.title}</strong><small>{movie.durationMinutes} phút · {movie.ageRating}</small></span></Link><ShowtimePicker key={movie.id} movieId={movie.id} compact onAuth={onClose} /></> : <p role="status">Phim đã chọn không có trong danh sách. Hãy chọn phim khác.</p>}
    </>}
  </Dialog>
}

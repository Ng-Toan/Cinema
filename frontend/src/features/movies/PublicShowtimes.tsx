import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../shared/api/client'
import './cinema-schedule.css'

type Showtime = { id: string; movieId: string; title: string; roomName: string; startAt: string; endAt: string }
export function PublicShowtimes({ date, movieId }: { date: string; movieId?: string }) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const query = useQuery({
    queryKey: ['public-showtimes', date, movieId],
    queryFn: async ({ signal }) => (await apiClient.get<Showtime[]>('/api/showtimes', { params: { date, movieId }, signal })).data,
    retry: false, refetchInterval: 15000, gcTime: 0,
  })
  const rows = query.data?.filter(show => Date.parse(show.startAt) > now)
  if (query.isPending) return <p role="status">Đang tải lịch chiếu…</p>
  if (query.isError) return <div role="alert"><p>Không tải được lịch chiếu.</p><button onClick={() => void query.refetch()}>Thử lại lịch chiếu</button></div>
  if (!rows?.length) return <p role="status">Chưa có suất chiếu cho ngày này. Bạn có thể chọn ngày khác.</p>
  const time = (value: string) => new Date(value).toLocaleTimeString('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit',
  })
  return <ul className="cinema-showtimes">{rows.map(show => <li className="cinema-showtime" key={show.id}>
    {!movieId && <Link to={`/movies/${show.movieId}?date=${date}#showtimes`}>{show.title}</Link>}
        <strong>{time(show.startAt)}</strong><span>{show.roomName}</span>
    {Date.parse(show.startAt) - 15 * 60000 > now
      ? <Link to={`/booking?showtimeId=${encodeURIComponent(show.id)}`}>Chọn ghế</Link>
      : <span>Đã đóng bán</span>}
  </li>)}</ul>
}

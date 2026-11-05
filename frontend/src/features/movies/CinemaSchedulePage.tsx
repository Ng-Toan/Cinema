import { PublicShowtimes } from './PublicShowtimes'
import { MoviePoster } from './MoviePoster'
import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { CalendarDays, ChevronLeft, ChevronRight, Clock3 } from 'lucide-react'
import { catalogueSource as dataSource } from './catalogueSource'
import { catalogueApi } from './catalogueApi'
import { calendarDay, cinemaDayRows, cinemaWeek, isCalendarDate, loadCinemaSchedule, vietnamToday } from './cinemaSchedule'
import './cinema-schedule.css'

const dayNames = ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy', 'Chủ nhật']
const displayDate = (date: string) => new Date(date + 'T12:00:00+07:00').toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', day: '2-digit', month: '2-digit', year: 'numeric' })
const displayTime = (time: string) => new Date(time).toLocaleTimeString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit' })

export default function CinemaSchedulePage() {
  const [params, setParams] = useSearchParams(), [now, setNow] = useState(Date.now)
  const today = vietnamToday(new Date(now)), requested = params.get('date')
  const selected = requested && isCalendarDate(requested) ? requested : today
  const week = cinemaWeek(selected)
  const query = useQuery({ queryKey: ['cinema-schedule', dataSource], queryFn: ({ signal }) => loadCinemaSchedule(catalogueApi, signal), enabled: dataSource === 'mock', retry: false, staleTime: 0, gcTime: 0 })
  const rows = cinemaDayRows(query.data || [], selected), count = rows.reduce((sum, row) => sum + row.showtimes.length, 0)
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 15000); return () => clearInterval(timer) }, [])
  function choose(date: string) { const next = new URLSearchParams(params); next.set('date', date); setParams(next) }
  return <div className="cinema-schedule-page"><main className="cinema-schedule-main">
    <div className="cinema-schedule-heading"><div><p className="eyebrow">CINEMA / HẸN NHAU Ở RẠP</p><h1>Lịch chiếu tại Cinema</h1><p>Chọn một ngày. Tìm câu chuyện dành cho bạn.</p></div><CalendarDays size={44} strokeWidth={1.2} aria-hidden="true" /></div>
    {dataSource === 'mock' && <p className="cinema-schedule-note">Lịch chiếu demo · Thời gian và phòng chiếu minh họa, chưa phải lịch bán vé thật.</p>}
    <section className="cinema-calendar" aria-label="Lịch chiếu theo tuần">
      <div className="cinema-week-heading"><h2>{new Date(week[0] + 'T12:00:00+07:00').toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', month: 'long', year: 'numeric' })}</h2><div><button type="button" onClick={() => choose(today)}>Hôm nay</button><button type="button" aria-label="Tuần trước" onClick={() => choose(calendarDay(selected, -7))}><ChevronLeft size={20} /></button><button type="button" aria-label="Tuần sau" onClick={() => choose(calendarDay(selected, 7))}><ChevronRight size={20} /></button></div></div>
      <div className="cinema-week" role="group" aria-label="Chọn ngày chiếu">{week.map((date, index) => <button type="button" key={date} aria-pressed={date === selected} aria-current={date === today ? 'date' : undefined} aria-label={`${dayNames[index]}, ${displayDate(date)}${date === today ? ', hôm nay' : ''}`} onClick={() => choose(date)}><span>{dayNames[index]}</span><strong>{date.slice(8)}</strong><small>{date === today ? 'Hôm nay' : date.slice(5, 7) + '/' + date.slice(0, 4)}</small></button>)}</div>
    </section>
    {requested && !isCalendarDate(requested) && <p role="status" className="cinema-schedule-note">Ngày trong đường dẫn không hợp lệ. Đang hiển thị lịch hôm nay.</p>}
    <section className="cinema-day-results" aria-label={`Lịch chiếu ngày ${displayDate(selected)}`}>
      <div className="cinema-day-heading"><h2>{displayDate(selected)}</h2>{query.isSuccess && <p role="status">{count > 0 ? `${rows.filter(row => row.showtimes.length).length} phim · ${count} suất chiếu` : rows.some(row => row.state === 'UNRELEASED') ? 'Chưa mở bán' : 'Chưa có suất chiếu'}</p>}</div>
      {dataSource === 'api' ? <PublicShowtimes date={selected} /> : query.isPending ? <div className="cinema-schedule-state" role="status"><span className="skeleton line-skeleton" /><p>Đang tải lịch chiếu của rạp…</p></div> : query.isError ? <div className="cinema-schedule-state" role="alert"><h3>Chưa tải được lịch chiếu</h3><p>{query.error instanceof Error ? query.error.message : 'Vui lòng thử lại.'}</p><button type="button" onClick={() => void query.refetch()}>Thử lại lịch chiếu</button></div> : !rows.length ? <div className="cinema-schedule-state"><CalendarDays size={32} aria-hidden="true" /><h3>Chưa có lịch chiếu cho ngày này</h3><p>Bạn có thể chọn ngày khác hoặc quay lại khi lịch mới được công bố.</p><button type="button" onClick={() => choose(today)}>Xem lịch hôm nay</button></div> : <div className="cinema-film-list">{rows.map(({ movie, state, showtimes }) => <article className="cinema-film" key={movie.id}>
        <Link to={`/movies/${movie.id}`} className="cinema-film-poster" aria-label={`Chi tiết ${movie.title}`}><MoviePoster src={movie.posterUrl} alt={`Poster ${movie.title}`} width="144" height="202" loading="lazy" /></Link>
        <div className="cinema-film-content"><div className="cinema-film-title"><span className="cinema-film-age">{movie.ageRating}</span><h3><Link to={`/movies/${movie.id}`}>{movie.title}</Link></h3></div><p className="cinema-film-facts"><span><Clock3 size={14} aria-hidden="true" />{movie.durationMinutes} phút</span><span>{movie.language}</span></p>
          {state === 'UNRELEASED' ? <p className="cinema-unreleased">Chưa mở bán cho ngày này. Lịch chiếu sẽ được cập nhật.</p> : <div className="cinema-showtimes">{showtimes.map(show => {
            const closed = show.status === 'SALES_CLOSED' || Date.parse(show.salesCloseAt) <= now
            const unavailable = show.status !== 'AVAILABLE' || closed
            const content = <><small>{show.room}</small><strong>{displayTime(show.startAt)}</strong><span>{show.format}</span><em>{show.status === 'SOLD_OUT' ? 'Hết chỗ' : closed ? 'Đã đóng bán' : 'Còn suất'}</em></>
            const label = `${displayTime(show.startAt)}, ${movie.title}, ${show.room}`
            return unavailable ? <button className="cinema-showtime" type="button" key={show.id} disabled aria-label={`${label}, ${show.status === 'SOLD_OUT' ? 'hết chỗ' : 'đã đóng bán'}`}>{content}</button> : <Link className="cinema-showtime" key={show.id} aria-label={label} to={`/booking?${new URLSearchParams({ movieId: movie.id, showtimeId: show.id, date: selected })}`} onClick={event => { if (Date.parse(show.salesCloseAt) <= Date.now()) { event.preventDefault(); setNow(Date.now()) } }}>{content}</Link>
          })}</div>}
        </div>
      </article>)}</div>}
    </section>
  </main></div>
}

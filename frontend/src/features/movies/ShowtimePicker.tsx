import { PublicShowtimes } from './PublicShowtimes'
import { isCalendarDate, vietnamToday } from './cinemaSchedule'
import { realAuth } from '../auth/realSession'
import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { catalogueApi } from './catalogueApi'
import { catalogueSource as dataSource } from './catalogueSource'
import { useCinemaSession as useDemoSession } from '../auth/demoSession'

export function ShowtimePicker({ movieId, compact = false, onAuth }: { movieId: string; compact?: boolean; onAuth?: () => void }) {
  const [params, setParams] = useSearchParams()
  const location = useLocation()
  const session = useDemoSession()
  const [now, setNow] = useState(Date.now)
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 15000); return () => clearInterval(timer) }, [])
  const schedule = useQuery({ queryKey: ['schedule', dataSource, movieId], queryFn: ({ signal }) => catalogueApi.schedule(movieId, signal), enabled: dataSource === 'mock', retry: false, staleTime: 0, gcTime: 0 })
  const days = schedule.data || []
  const selectedDate = params.get('date') || days[0]?.date
  const day = days.find(day => day.date === selectedDate)
  const selected = day?.showtimes.find(show => show.id === params.get('showtimeId') && show.movieId === movieId && show.status === 'AVAILABLE' && Date.parse(show.salesCloseAt) > now)
  function choose(date: string, showtimeId?: string) {
    const next = new URLSearchParams(params); next.set('date', date)
    if (compact) next.set('movieId', movieId)
    if (showtimeId) next.set('showtimeId', showtimeId); else next.delete('showtimeId')
    next.delete('stage'); setParams(next, { replace: true })
  }
  const returnParams = new URLSearchParams(params); returnParams.set('stage', 'seats')
  returnParams.delete('booking'); returnParams.delete('movieId')
  const returnTo = `/movies/${movieId}?` + returnParams.toString() + '#showtimes'
  const backgroundParams = new URLSearchParams(params); backgroundParams.delete('booking')
  const backgroundLocation = { ...location, search: backgroundParams.size ? '?' + backgroundParams.toString() : '' }
  if (dataSource === 'api') {
    const requested = params.get('date')
    const date = requested && isCalendarDate(requested) ? requested : vietnamToday(new Date(now))
    return <div className="showtime-picker">
      <label>Ngày chiếu <input type="date" value={date} onChange={event => {
        if (isCalendarDate(event.target.value)) choose(event.target.value)
      }} /></label>
      <PublicShowtimes date={date} movieId={movieId} />
    </div>
  }
  return <div className={`showtime-picker ${compact ? 'compact' : ''}`}>
    {schedule.isPending ? <p role="status">Đang tải lịch chiếu…</p> : schedule.isError ? <div role="alert"><p>Không tải được lịch chiếu.</p><button onClick={() => void schedule.refetch()}>Thử lại lịch chiếu</button></div> : !days.length ? <p role="status">Phim hiện chưa có lịch chiếu. Hẹn bạn quay lại sau.</p> : <>
      <div className="date-strip" role="group" aria-label="Chọn ngày xem">{days.map(item => <button key={item.date} type="button" aria-pressed={selectedDate === item.date} onClick={() => choose(item.date)}><span>{new Date(item.date + 'T12:00:00+07:00').toLocaleDateString('vi-VN', { weekday: 'short' })}</span><strong>{item.date.slice(8)}/{item.date.slice(5, 7)}</strong></button>)}</div>
      {!day ? <p role="status">Ngày đã chọn không có trong lịch hiện tại. Vui lòng chọn ngày khác.</p> : day.state === 'UNRELEASED' ? <p role="status">Chưa mở bán cho ngày này. Theo dõi lịch chiếu sắp tới nhé.</p> : !day.showtimes.length ? <p role="status">Không có suất chiếu trong ngày này.</p> : <>
        <p className="schedule-caption">Một rạp · Chọn giờ chiếu phù hợp với bạn</p>
        <div className="showtime-list">{day.showtimes.map(show => {
          const closed = show.status === 'SALES_CLOSED' || Date.parse(show.salesCloseAt) <= now
          const disabled = show.status !== 'AVAILABLE' || closed
          return <button key={show.id} type="button" disabled={disabled} aria-pressed={selected?.id === show.id} onClick={() => choose(day.date, show.id)}>
            <strong>{new Date(show.startAt).toLocaleTimeString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit' })}</strong><span>{show.room} · {show.format}</span><small>{show.status === 'SOLD_OUT' ? 'Hết chỗ' : closed ? 'Đã đóng bán' : 'Còn suất'}</small>
          </button>
        })}</div>
      </>}
      {params.has('showtimeId') && !selected && <p className="field-error" role="status">Suất đã chọn không còn khả dụng. Vui lòng chọn lại.</p>}
      {selected && <div className="selection-summary" aria-live="polite">
        <p><strong>Lựa chọn của bạn</strong><br />{selectedDate} · {new Date(selected.startAt).toLocaleTimeString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit' })} · {selected.room}</p>
        {params.get('stage') === 'seats' ? <Link className="button-primary stage-notice" onClick={onAuth} to={`/booking?movieId=${encodeURIComponent(movieId)}&showtimeId=${encodeURIComponent(selected.id)}&date=${selectedDate}`}>Chọn ghế cho suất này</Link> : <button className="primary" onClick={() => { setNow(Date.now()); if (Date.parse(selected.salesCloseAt) <= Date.now()) return; const next = new URLSearchParams(params); next.set('stage', 'seats'); setParams(next, { replace: true }) }}>Tiếp tục với suất này</button>}
        {!session && dataSource === 'mock' && <Link className="text-action" onClick={onAuth} to={`/login?returnTo=${encodeURIComponent(returnTo)}`} state={{ backgroundLocation }}>{realAuth ? 'Đăng nhập và trở lại suất này' : 'Đăng nhập demo và trở lại suất này'}</Link>}
        {session && <p className="hint">{realAuth ? 'Bạn đã đăng nhập. Suất và đặt vé trên giao diện này vẫn là dữ liệu demo.' : 'Bạn đang dùng phiên demo. Không có quyền đặt vé thật.'}</p>}
      </div>}
    </>}
  </div>
}

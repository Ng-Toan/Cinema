import type { CatalogueService, Movie, ShowDay } from './catalogueTypes'

export type CinemaMovieSchedule = { movie: Movie; days: ShowDay[] }
export function vietnamToday(now = new Date()) { return now.toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }) }
export function isCalendarDate(value: string) { const stamp = Date.parse(value + 'T12:00:00Z'); return /^\d{4}-\d{2}-\d{2}$/.test(value) && Number.isFinite(stamp) && new Date(stamp).toISOString().slice(0, 10) === value }
export function calendarDay(date: string, offset: number) { return new Date(Date.parse(date + 'T12:00:00Z') + offset * 86400000).toISOString().slice(0, 10) }
export function cinemaWeek(date: string) {
  const weekday = new Date(date + 'T12:00:00Z').getUTCDay()
  const monday = calendarDay(date, -(weekday + 6) % 7)
  return Array.from({ length: 7 }, (_, index) => calendarDay(monday, index))
}
// Aggregate the existing public catalogue adapter; no separate mock data or new endpoint.
export async function loadCinemaSchedule(service: CatalogueService, signal?: AbortSignal): Promise<CinemaMovieSchedule[]> {
  const movies = await service.list('now', signal)
  return Promise.all(movies.map(async movie => ({ movie, days: await service.schedule(movie.id, signal) })))
}
export function cinemaDayRows(schedule: CinemaMovieSchedule[], date: string) {
  return schedule.flatMap(entry => {
    const day = entry.days.find(day => day.date === date)
    if (!day || day.state === 'NO_SHOWS' || day.state === 'OPEN' && !day.showtimes.length) return []
    return [{ movie: entry.movie, state: day.state, showtimes: [...day.showtimes].sort((a, b) => Date.parse(a.startAt) - Date.parse(b.startAt)) }]
  }).sort((a, b) => (a.showtimes[0]?.startAt || 'z').localeCompare(b.showtimes[0]?.startAt || 'z') || a.movie.title.localeCompare(b.movie.title, 'vi'))
}

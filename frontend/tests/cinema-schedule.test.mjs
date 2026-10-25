import { test } from 'node:test'
import assert from 'node:assert/strict'
import { cinemaWeek, calendarDay, isCalendarDate, vietnamToday, loadCinemaSchedule, cinemaDayRows } from '../src/features/movies/cinemaSchedule.ts'
import { createMockCatalogue } from '../src/features/movies/mockCatalogue.ts'

test('cinema calendar runs Monday–Sunday across month/leap boundaries in Vietnam', () => {
 assert.deepEqual(cinemaWeek('2026-11-01'), ['2026-10-26','2026-10-27','2026-10-28','2026-10-29','2026-10-30','2026-10-31','2026-11-01'])
 assert.equal(calendarDay('2024-03-01', -1), '2024-02-29')
 assert.equal(vietnamToday(new Date('2026-10-25T17:00:00Z')), '2026-10-26')
 assert.equal(isCalendarDate('2026-02-30'), false); assert.equal(isCalendarDate('2024-02-29'), true)
})

test('whole-day cinema schedule reuses catalogue IDs, slots and unavailable states', async () => {
 const service = createMockCatalogue({ scenario:'ready', count:6, delay:0 })
 const all = await loadCinemaSchedule(service), day = all[0].days[1].date
 const rows = cinemaDayRows(all, day)
 assert.equal(rows.length, 6); assert.equal(rows.reduce((sum,row)=>sum+row.showtimes.length,0),18)
 for(const row of rows){
  assert.deepEqual(row.showtimes, (await service.schedule(row.movie.id))[1].showtimes)
  assert.ok(row.showtimes.every(show=>typeof show.id==='string'&&show.movieId===row.movie.id))
 }
 assert.ok(cinemaDayRows(all,all[0].days[2].date).every(row=>row.showtimes.every(show=>show.status==='SOLD_OUT')))
 assert.ok(cinemaDayRows(all,all[0].days[3].date).every(row=>row.state==='UNRELEASED'))
 assert.equal(cinemaDayRows(all,all[0].days[4].date).length,0)
 assert.equal(cinemaDayRows(all,calendarDay(day,14)).length,0)
})

test('cinema aggregation propagates API failure and abort instead of substituting mock slots', async () => {
 const controller = new AbortController(); controller.abort()
 await assert.rejects(loadCinemaSchedule(createMockCatalogue({scenario:'ready',count:6,delay:0}),controller.signal),{name:'AbortError'})
 let calls=0
 await assert.rejects(loadCinemaSchedule({list:async()=>{calls++;throw Error('API unavailable')}}),/API unavailable/)
 assert.equal(calls,1)
})

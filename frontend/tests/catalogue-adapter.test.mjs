import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createMockCatalogue, demoMovies } from '../src/features/movies/mockCatalogue.ts'
const ready = { scenario: 'ready', count: 6, delay: 0 }
test('catalogue keeps bigint IDs exact and list/detail/schedule use one fixture set', async () => {
  const service = createMockCatalogue(ready)
  const now = await service.list('now'), soon = await service.list('soon')
  assert.equal(now.length, 6); assert.equal(soon.length, 3)
  assert.equal(now[0].id, '9007199254740993')
  for (const movie of [...now, ...soon]) {
    assert.equal(typeof movie.id, 'string')
    assert.deepEqual(await service.detail(movie.id), movie)
    const days = await service.schedule(movie.id)
    assert.equal(days.length, 7)
    days.flatMap(day => day.showtimes).forEach(show => { assert.equal(show.movieId, movie.id); assert.equal(typeof show.id, 'string'); assert.ok(Date.parse(show.startAt) > Date.parse(show.salesCloseAt)) })
    if (movie.status === 'soon') assert.ok(days.every(day => day.state === 'UNRELEASED'))
    else { assert.ok(days[2].showtimes.every(show => show.status === 'SOLD_OUT')); assert.equal(days[3].state, 'UNRELEASED'); assert.equal(days[4].state, 'NO_SHOWS') }
  }
  await assert.rejects(service.detail('not-found'), error => error.code === 'NOT_FOUND')
})
test('mock states, count variations, pagination and abort remain isolated at service boundary', async () => {
  for (const count of [0, 1, 2, 3, 6]) assert.equal((await createMockCatalogue({ ...ready, count }).list('now')).length, count)
  assert.deepEqual(await createMockCatalogue({ ...ready, scenario: 'empty' }).list('now'), [])
  await assert.rejects(createMockCatalogue({ ...ready, scenario: 'error' }).list('now'), /Không tải/)
  assert.deepEqual(await createMockCatalogue({ ...ready, scenario: 'no-shows' }).schedule(demoMovies[0].id), [])
  const service = createMockCatalogue(ready)
  const first = await service.reviews(demoMovies[0].id, 1), second = await service.reviews(demoMovies[0].id, 2)
  assert.equal(first.total, 3); assert.equal(second.pages, 2); assert.equal(second.items.length, 1)
  assert.notEqual(first.items[0].id, second.items[0].id)
  const controller = new AbortController()
  const pending = createMockCatalogue({ ...ready, delay: 5000 }).list('now', controller.signal)
  controller.abort(); await assert.rejects(pending, error => error.name === 'AbortError')
})

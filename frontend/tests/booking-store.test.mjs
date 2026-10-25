import test from 'node:test'
import assert from 'node:assert/strict'
import { createBookingStore } from '../src/features/customer/bookingStore.ts'
import { demoMovies, createMockCatalogue } from '../src/features/movies/mockCatalogue.ts'
const movie = demoMovies[0]
function setup(scenario = 'ready') {
 let now = Date.now(), data = new Map()
 const storage = { getItem: key => data.get(key) || null, setItem: (key, value) => data.set(key, value), removeItem: key => data.delete(key) }
 const store = createBookingStore(storage, () => now, scenario)
 const show = { id: '900719925474099399', movieId: movie.id, room: 'Phòng 1', startAt: new Date(now + 7200000).toISOString(), salesCloseAt: new Date(now + 6300000).toISOString(), format: '2D', status: 'AVAILABLE' }
 return { store, show, storage, advance: value => { now += value }, clock: () => now }
}
test('hold limits, atomic conflict, generation, edit/reload preserves deadline and expired hold cannot pay', () => {
 const { store, show, storage, clock, advance } = setup()
 assert.throws(() => store.hold(movie, show, []))
 assert.throws(() => store.hold(movie, show, ['1001', '1003']))
 assert.equal(Object.keys(store.snapshot().holds).length, 0)
 const hold = store.hold(movie, show, ['1001', '1002']); advance(10000)
 const changed = store.hold(movie, show, ['1004'], hold.generation)
 assert.equal(changed.expiresAt, hold.expiresAt)
 assert.throws(() => store.hold(movie, show, ['1005'], hold.generation))
 const reloaded = createBookingStore(storage, clock)
 assert.equal(reloaded.snapshot().holds[show.id].expiresAt, hold.expiresAt)
 advance(300000); assert.throws(() => reloaded.pay(show.id, 'success'))
 assert.throws(() => reloaded.food(show.id, { '101': 1 }))
})
test('cutoff and sold seats, product limits, payment idempotence and immutable order snapshot', () => {
 const { store, show } = setup()
 assert.throws(() => store.hold(movie, { ...show, movieId: 'other' }, ['1001']))
 const hold = store.hold(movie, show, ['1001', '1002'])
 assert.throws(() => store.food(show.id, { '103': 1 }))
 assert.throws(() => store.food(show.id, { '101': 6 }))
 store.food(show.id, { '101': 2, '102': 1 })
 const order = store.pay(show.id, 'success')
 assert.equal(order.total, 290000)
 assert.equal(store.pay(show.id, 'success').id, order.id)
 assert.equal(store.snapshot().orders.length, 1)
 assert.throws(() => store.hold(movie, show, ['1001']))
 hold.seats.push('1004'); assert.equal(order.hold.seats.length, 2)
})
test('pending check and expiry are service state; cancel/refund idempotence and 60-minute boundary', () => {
 const { store, show, advance } = setup()
 store.hold(movie, show, ['1001']); const order = store.pay(show.id, 'pending')
 assert.equal(store.check(order.id).status, 'PENDING'); advance(2100)
 assert.equal(store.check(order.id).status, 'CONFIRMED')
 store.cancel(order.id); store.cancel(order.id)
 assert.equal(store.snapshot().orders[0].status, 'REFUND_PENDING'); advance(2100)
 assert.equal(store.snapshot().orders[0].status, 'REFUNDED')
 const late = setup(); late.store.hold(movie, late.show, ['1001']); const confirmed = late.store.pay(late.show.id, 'success'); late.advance(3600001)
 assert.throws(() => late.store.cancel(confirmed.id))
 const expired = setup(); expired.store.hold(movie, expired.show, ['1001']); const pending = expired.store.pay(expired.show.id, 'pending'); expired.advance(300001)
 assert.equal(expired.store.check(pending.id).status, 'EXPIRED')
})
test('all payment outcomes, conflict scenario, profile validation and namespace clear', () => {
 for (const [outcome, status] of [['failure', 'FAILED'], ['cancel', 'CANCELLED'], ['expired', 'EXPIRED']]) { const { store, show } = setup(); store.hold(movie, show, ['1001']); assert.equal(store.pay(show.id, outcome).status, status) }
 const { store, show } = setup('conflict'); assert.throws(() => store.hold(movie, show, ['1001', '1002'])); assert.equal(Object.keys(store.snapshot().holds).length, 0)
 assert.throws(() => store.profile({ name: 'A', phone: 'bad', birthday: '' }))
 store.profile({ name: 'Khách thử', phone: '0901234567', birthday: '2000-01-01' }); store.read(); assert.equal(store.snapshot().welcomeRead, true)
 store.clear(); assert.equal(store.snapshot().profile.name, 'Khách demo'); assert.equal(store.snapshot().orders.length, 0)
})
test('catalogue future day and booking IDs stay exact strings', async () => {
 const catalogue = createMockCatalogue({ scenario: 'ready', count: 6, delay: 0 })
 const days = await catalogue.schedule(movie.id), show = days[1].showtimes[0]
 const store = createBookingStore()
 assert.equal(store.hold(movie, show, ['1001']).show.id, show.id)
 assert.equal(typeof show.id, 'string')
})

test('older demo snapshots migrate at adapter boundary and malformed storage does not crash UI reads', () => {
 const { store, show, storage, clock } = setup()
 store.hold(movie, show, ['1001']); const order = store.pay(show.id, 'success')
 const key = 'cinema.demo.customer.v2', saved = JSON.parse(storage.getItem(key))
 delete saved.holds[show.id].seatDetails; delete saved.orders[0].hold.seatDetails; delete saved.orders[0].foodDetails
 storage.setItem(key, JSON.stringify(saved))
 const restored = createBookingStore(storage, clock)
 assert.equal(restored.snapshot().orders[0].hold.seatDetails[0].label, 'A1')
 assert.equal(restored.snapshot().orders[0].id, order.id)
 storage.setItem(key, '{bad')
 assert.equal(restored.snapshot().orders[0].id, order.id)
})

test('unreadable demo storage stays untouched and write denial keeps latest in-memory mutations', () => {
 const { show } = setup()
 const corrupt = JSON.stringify({ holds: {}, orders: [], profile: { name: {} } })
 let raw = corrupt
 const storage = { getItem: () => raw, setItem: (_key, value) => { raw = value }, removeItem: () => { raw = null } }
 const store = createBookingStore(storage)
 assert.equal(store.snapshot().profile.name, 'Khách demo')
 assert.equal(raw, corrupt, 'an automatic refresh must not overwrite malformed saved data')
 store.hold(movie, show, ['1001']); assert.equal(store.snapshot().holds[show.id].seats[0], '1001')
 assert.equal(raw, corrupt)
 const denied = createBookingStore({ getItem: () => { throw new Error('denied') }, setItem: () => { throw new Error('denied') }, removeItem: () => { throw new Error('denied') } })
 denied.hold(movie, show, ['1002']); denied.food(show.id, { '101': 1 })
 assert.equal(denied.snapshot().holds[show.id].quantities['101'], 1)
 denied.clear(); assert.equal(denied.snapshot().orders.length, 0)
})

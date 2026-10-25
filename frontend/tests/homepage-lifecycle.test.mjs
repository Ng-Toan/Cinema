import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createEffectScope } from '../src/features/homepage/effectScope.js'

test('homepage scopes release resources and isolate scene APIs on route exit', async () => {
  const keys = ['window', 'document', 'requestAnimationFrame', 'cancelAnimationFrame']
  const saved = new Map(keys.map(key => [key, Object.getOwnPropertyDescriptor(globalThis, key)]))
  const frames = new Map()
  let sequence = 0, disconnected = 0, events = 0, timerRan = false
  class Observer { disconnect() { disconnected++ } }
  const win = Object.assign(new EventTarget(), { ResizeObserver: Observer, MutationObserver: Observer, IntersectionObserver: Observer })
  const doc = Object.assign(new EventTarget(), { hidden: false, documentElement: { dataset: {} }, body: { classList: { remove() {} } } })
  Object.assign(globalThis, { window: win, document: doc, requestAnimationFrame: callback => { frames.set(++sequence, callback); return sequence }, cancelAnimationFrame: id => frames.delete(id) })
  const animations = []
  const root = { querySelector() { return null }, querySelectorAll() { return [] }, getAnimations() { return animations } }
  try {
    const scope = createEffectScope(root)
    scope.window.cinemaHero = { setVisible() {} }
    assert.equal(win.cinemaHero, undefined, 'scene APIs must not leak to the real window')
    scope.listen(win, 'probe', () => events++)
    win.dispatchEvent(new Event('probe'))
    assert.equal(events, 1)
    scope.frame(() => assert.fail('disposed frame ran'))
    scope.timeout(() => { timerRan = true }, 5)
    scope.ResizeObserver(() => {})
    scope.dispose(); scope.dispose()
    assert.equal(frames.size, 0)
    assert.equal(disconnected, 1)
    win.dispatchEvent(new Event('probe'))
    assert.equal(events, 1)
    await new Promise(resolve => setTimeout(resolve, 15))
    assert.equal(timerRan, false)
    assert.equal(scope.frame(() => {}), 0)
    const remount = createEffectScope(root)
    assert.equal(remount.window.cinemaHero, undefined)
    doc.hidden = true
    remount.frame(() => {})
    assert.equal(frames.size, 0, 'hidden tab must not keep requesting animation frames')
    doc.hidden = false
    doc.dispatchEvent(new Event('visibilitychange'))
    assert.equal(frames.size, 1, 'visibility restores the suspended clock exactly once')
    let resumed = 0, manualResumed = 0
    const running = { playState: 'running', pause() { this.playState = 'paused' }, play() { resumed++; this.playState = 'running' } }
    const manual = { playState: 'paused', pause() {}, play() { manualResumed++ } }
    animations.push(running, manual)
    doc.hidden = true; doc.dispatchEvent(new Event('visibilitychange'))
    assert.equal(running.playState, 'paused')
    win.dispatchEvent(new CustomEvent('cinema:overlay', { detail: true }))
    doc.hidden = false; doc.dispatchEvent(new Event('visibilitychange'))
    assert.equal(resumed, 0, 'visible tab must stay suspended while overlay remains open')
    win.dispatchEvent(new CustomEvent('cinema:overlay', { detail: false }))
    assert.equal(resumed, 1)
    assert.equal(manualResumed, 0, 'never resume an animation the visitor had paused')
    animations.length = 0
    remount.dispose()
    assert.equal(frames.size, 0)
  } finally {
    for (const [key, descriptor] of saved) {
      if (descriptor) Object.defineProperty(globalThis, key, descriptor)
      else delete globalThis[key]
    }
  }
})

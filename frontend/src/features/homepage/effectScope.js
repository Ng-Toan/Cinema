import Lenis from './vendor/lenis.js'

// Per-mount resources. No browser prototypes or global functions are patched.
export function createEffectScope(root) {
  const frames = new Set(), timers = new Set(), observers = [], engines = [], cleanups = []
  const controller = new AbortController()
  let disposed = false, blocked = false
  const local = Object.assign(Object.create(null), { Lenis })
  const suspended = new Set(), pausedAnimations = new Set()
  const scope = {
    get disposed() { return disposed },
    get blocked() { return blocked },
    window: new Proxy(window, {
      get(target, key) { if (key in local) return local[key]; const value = target[key]; return typeof value === 'function' ? value.bind(target) : value },
      set(_target, key, value) { local[key] = value; return true },
    }),
    document: new Proxy(document, {
      get(target, key) {
        if (key === 'querySelector') return selector => root.querySelector(selector)
        if (key === 'querySelectorAll') return selector => root.querySelectorAll(selector)
        if (key === 'getElementById') return id => root.querySelector(`#${CSS.escape(id)}`)
        const value = target[key]; return typeof value === 'function' ? value.bind(target) : value
      },
    }),
    listen(target, event, listener, options) {
      const actual = target === scope.document ? document : target === scope.window ? window : target
      const guarded = (...args) => { if (!disposed) listener(...args) }
      actual.addEventListener(event, guarded, options)
      cleanups.push(() => actual.removeEventListener(event, guarded, options))
    },
    frame(callback) {
      if (disposed) return 0
      if (blocked || document.hidden) { suspended.add(callback); return 0 }
      const id = requestAnimationFrame(time => { frames.delete(id); if (!disposed) callback(time) })
      frames.add(id); return id
    },
    cancelFrame(id) { frames.delete(id); cancelAnimationFrame(id) },
    timeout(callback, delay) {
      const id = setTimeout(() => { timers.delete(id); if (!disposed) callback() }, delay)
      timers.add(id); return id
    },
    clearTimeout(id) { timers.delete(id); clearTimeout(id) },
    lenis(options) { const instance = new Lenis(options); engines.push(instance); return instance },
    fetch(url) { return fetch(url, { signal: controller.signal }) },
    dispose() {
      if (disposed) return
      disposed = true; controller.abort()
      suspended.clear(); pausedAnimations.clear()
      frames.forEach(cancelAnimationFrame); timers.forEach(clearTimeout)
      observers.forEach(observer => observer.disconnect()); cleanups.forEach(cleanup => cleanup())
      engines.forEach(engine => engine.destroy())
      root.getAnimations({ subtree: true }).forEach(animation => animation.cancel())
      root.querySelectorAll('video').forEach(video => { video.pause(); video.removeAttribute('src'); video.querySelectorAll('source').forEach(source => source.removeAttribute('src')); video.load() })
      delete document.documentElement.dataset.scrollEngine
      document.body.classList.remove('modal-open')
    },
  }
  function resumeFrames() {
    if (disposed || blocked || document.hidden) return
    const callbacks = [...suspended]; suspended.clear(); callbacks.forEach(callback => scope.frame(callback))
  }
  scope.listen(document, 'visibilitychange', syncMotion)
  for (const name of ['ResizeObserver', 'MutationObserver', 'IntersectionObserver']) {
    scope[name] = (callback, options) => {
      const observer = new window[name]((...args) => { if (!disposed) callback(...args) }, options)
      observers.push(observer); return observer
    }
  }
  function syncMotion() {
    const paused = blocked || document.hidden
    root.toggleAttribute?.('data-motion-suspended', paused)
    if (paused) {
      local.cinemaHero?.setVisible(false)
      engines.forEach(engine => engine.stop())
      root.getAnimations({ subtree: true }).forEach(animation => {
        if (animation.playState === 'running') { pausedAnimations.add(animation); animation.pause() }
      })
    } else {
      const hero = root.querySelector('.hero')?.getBoundingClientRect()
      local.cinemaHero?.setVisible(!!hero && hero.bottom > 0 && hero.top < innerHeight)
      engines.forEach(engine => engine.start())
      pausedAnimations.forEach(animation => { if (animation.playState === 'paused') animation.play() })
      pausedAnimations.clear()
      resumeFrames()
    }
  }
  function syncOverlay(open) { blocked = open; syncMotion() }
  scope.listen(window, 'cinema:overlay', event => syncOverlay(event.detail))
  // A direct ?booking=1 can open a child dialog before this scene mounts.
  queueMicrotask(() => { if (!disposed) syncOverlay(!!document.querySelector?.('dialog[open]')) })
  return scope
}

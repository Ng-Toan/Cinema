import { useEffect, type RefObject } from 'react'

export function useHomepageHeader(root: RefObject<HTMLElement | null>, homepage: boolean, closeMenu: () => void) {
  useEffect(() => {
    const header = root.current
    if (!homepage || !header) return
    let lastY = Math.max(0, window.scrollY), direction = 0, distance = 0, height = header.offsetHeight, frame = 0
    const observer = new ResizeObserver(() => { height = header.offsetHeight })
    observer.observe(header)
    function update() {
      frame = 0
      const y = Math.max(0, window.scrollY), delta = y - lastY
      lastY = y
      if (y > 64) header!.classList.add('is-scrolled')
      else if (y <= 24) { header!.classList.remove('is-scrolled'); if (innerWidth > 1100) closeMenu() }
      if (y <= 24) { header!.classList.remove('is-hidden'); direction = 0; distance = 0; return }
      if (Math.abs(delta) < 1) return
      const next = delta > 0 ? 1 : -1
      if (next !== direction) { direction = next; distance = 0 }
      distance += Math.abs(delta)
      if (direction < 0 && distance >= 6) header!.classList.remove('is-hidden')
      else if (direction > 0 && distance >= 18 && y > height && !header!.querySelector(':focus-visible') && !header!.classList.contains('menu-open')) header!.classList.add('is-hidden')
    }
    function scroll() { if (!frame) frame = requestAnimationFrame(update) }
    function focus() { header!.classList.remove('is-hidden') }
    window.addEventListener('scroll', scroll, { passive: true })
    header.addEventListener('focusin', focus)
    update()
    return () => {
      window.removeEventListener('scroll', scroll); header.removeEventListener('focusin', focus)
      cancelAnimationFrame(frame); observer.disconnect()
      header.classList.remove('is-scrolled', 'is-hidden')
    }
  }, [root, homepage, closeMenu])
}

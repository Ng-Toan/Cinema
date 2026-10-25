import { useEffect, useRef, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
export function Dialog({ title, onClose, children, className = '' }: { title: string; onClose: () => void; children: ReactNode; className?: string }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null
    const node = ref.current
    node?.showModal()
    window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: true }))
    return () => { node?.close(); window.dispatchEvent(new CustomEvent('cinema:overlay', { detail: false })); if (opener?.isConnected) opener.focus({ preventScroll: true }) }
  }, [])
  return createPortal(<dialog ref={ref} className={`customer-dialog ${className}`} aria-label={title} onCancel={event => { event.preventDefault(); onClose() }} onClick={event => { if (event.target === ref.current) { const rect = ref.current.getBoundingClientRect(); if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) onClose() } }}>
    <div className="dialog-heading"><h2>{title}</h2><button type="button" aria-label={`Đóng ${title.toLowerCase()}`} onClick={onClose}>×</button></div>{children}
  </dialog>, document.body)
}

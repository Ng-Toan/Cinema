import { dataSource, mockSettings } from '../../shared/data/config'
import { createBookingStore } from './bookingStore'
import { articles, infoPages, products, seats } from './demoFixtures'
let storage: Storage | undefined
try { storage = window.sessionStorage } catch { /* memory-only demo */ }
const store = createBookingStore(storage, Date.now, mockSettings.scenario)
// API mode explicitly reports unsupported capabilities; never guesses money/auth endpoints.
export function assertCustomerCapability() { if (dataSource !== 'mock') throw new Error('Chức năng này chưa được nối API. Chọn nguồn mock để trải nghiệm demo; không có yêu cầu tài chính hoặc tài khoản nào được gửi.') }
const guardedStore = new Proxy(store, { get(target, key, receiver) { const value = Reflect.get(target, key, receiver); return typeof value === 'function' ? (...args: unknown[]) => { if (key !== 'clear') assertCustomerCapability(); return Reflect.apply(value, target, args) } : value } })
export const customerService = {
  ...guardedStore,
  async load(signal?: AbortSignal) {
    assertCustomerCapability()
    await new Promise<void>((resolve, reject) => {
      const abort = () => { clearTimeout(timer); reject(new DOMException('Aborted', 'AbortError')) }
      const timer = setTimeout(() => { signal?.removeEventListener('abort', abort); resolve() }, mockSettings.delay)
      if (signal?.aborted) abort(); else signal?.addEventListener('abort', abort, { once: true })
    })
    if (mockSettings.scenario === 'error') throw new Error('Chưa tải được dữ liệu demo. Vui lòng thử lại.')
    return { ...store.snapshot(), products, seats, articles: mockSettings.scenario === 'empty' ? [] : articles, infoPages }
  },
}

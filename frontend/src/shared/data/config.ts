export type DataSource = 'mock' | 'api'
const configured = import.meta.env?.VITE_CINEMA_DATA_SOURCE || 'mock'
if (configured !== 'mock' && configured !== 'api') throw new Error('VITE_CINEMA_DATA_SOURCE phải là mock hoặc api.')
export const dataSource: DataSource = configured
// Development/test URLs only; no debug panel in customer UI.
const params = import.meta.env?.DEV && typeof window !== 'undefined' ? new URLSearchParams(window.location.search) : new URLSearchParams()
export const mockSettings = {
  scenario: params.get('mockState') || 'ready',
  count: Math.min(18, Math.max(0, Number(params.get('mockCount') ?? 6) || 0)),
  delay: Math.min(10000, Math.max(0, Number(params.get('mockDelay') ?? 450) || 0)),
}

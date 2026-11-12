import { apiClient } from '../../../shared/api/client'
export type Row = Record<string, string | number | null | undefined>
export type Cash = { rows: Row[]; totals: Row }
export type TicketActivity = { rows: Row[]; totals: Row }
export type Shows = { items: Row[]; total: number; summary: Row }
export type Groups = { items: Row[]; total: number; totals: Row }
export type Filters = { from: string; to: string; grain: string; movie: string; room: string; page: number; size: number }
export type Report = { range: Filters; asOf: string; consistency: string; cash: Cash; movies: Groups; foods: Groups; shows: Shows; operations: Row; automaticProcessingEnabled: boolean; ticketActivity?: TicketActivity }
export type Overview = { today: string; asOf: string; week: Cash; operations: Row; shows: Shows; bookings: Row[]; reviews: Row[]; automaticProcessingEnabled: boolean; ticketActivity?: TicketActivity }
export const money = (v: unknown) => Number(v ?? 0).toLocaleString('vi-VN', { maximumFractionDigits: 2 }) + ' ₫'
export const count = (v: unknown) => Number(v ?? 0).toLocaleString('vi-VN')
export const time = (v: unknown) => v ? new Date(String(v)).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }) : '—'
export const day = (v: unknown) => String(v).slice(0, 10)
export const state = (v: unknown) => ({ RUNNING: 'Đang chiếu', UPCOMING: 'Sắp chiếu', ENDED: 'Đã kết thúc', CANCELLED: 'Đã hủy', PENDING: 'Đang chờ', PROCESSING: 'Đang xử lý', UNKNOWN: 'Cần đối soát', FAILED: 'Thất bại đã xác minh', CONFIRMED: 'Đã xác nhận', SUCCEEDED: 'Thành công', HIDDEN: 'Đã ẩn', VISIBLE: 'Hiển thị' } as Record<string, string>)[String(v)] || String(v ?? '—')
export const code = (prefix: string, id: unknown) => prefix + '-' + String(id).padStart(3, '0')
export const showLink = (row: Row) => '/admin/showtimes?' + new URLSearchParams({ date: new Date(String(row.startAt)).toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }), movie: String(row.movieId), room: String(row.roomId), id: String(row.id) })
export const query = (f: Filters) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== ''))
const object = (v: unknown): v is Record<string, unknown> => !!v && typeof v === 'object' && !Array.isArray(v)
const periodTotalsShape = (v: unknown) => object(v) && Array.isArray(v.rows) && object(v.totals)
const activityShape = (v: unknown) => v === undefined || periodTotalsShape(v)
const showsShape = (v: unknown) => object(v) && Array.isArray(v.items) && object(v.summary)
export async function getOverview(scope: string, page: number, signal: AbortSignal): Promise<Overview> {
  const { data } = await apiClient.get<Overview>('/api/admin/reports/overview', { signal, params: { scope, page } })
  if (!object(data) || !object(data.operations) || !periodTotalsShape(data.week) || !showsShape(data.shows) || !Array.isArray(data.bookings) || !Array.isArray(data.reviews) || !activityShape(data.ticketActivity)) throw new Error('Phản hồi tổng quan không hợp lệ')
  return data
}
export async function getReport(f: Filters, signal: AbortSignal): Promise<Report> {
  const { data } = await apiClient.get<Report>('/api/admin/reports', { params: query(f), signal })
  if (!object(data) || !object(data.operations) || !periodTotalsShape(data.cash) || !showsShape(data.shows) || !object(data.movies) || !Array.isArray(data.movies.items) || !object(data.movies.totals) || !object(data.foods) || !Array.isArray(data.foods.items) || !object(data.foods.totals) || !activityShape(data.ticketActivity)) throw new Error('Phản hồi báo cáo không hợp lệ')
  return data
}

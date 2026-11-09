export const newsCategories: Record<string, string> = { MOVIES: 'Tin điện ảnh', CINEMA: 'Tại Cinema', INSIGHTS: 'Góc điện ảnh' }
export type NewsCard = { id: string; title: string; slug: string; category: string; summary: string; imageUrl: string | null; status: string; publishedAt: string | null; updatedAt: string; featured: boolean; version: string }
export type NewsPage = { featured: NewsCard[]; items: NewsCard[]; total: number; page: number; size: number }
export type NewsDetail = { article: NewsCard; content: string; imageKey: string | null; related: NewsCard[] }
export const newsDate = (value: string | null) => value ? new Date(value).toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }) : 'Chưa công bố'
export const newsImage = (value: string | null) => value ? new URL(value, import.meta.env.VITE_API_BASE_URL || window.location.origin).href : undefined
export function safeNewsLink(value: string) {
  if (!value || /[\s\\]/.test(value) || [...value].some(c => c.charCodeAt(0) < 32 || c.charCodeAt(0) >= 127 && c.charCodeAt(0) <= 159)) return false
  if (value.startsWith('/') && !value.startsWith('//')) return true
  try { const url = new URL(value); return ['https:', 'http:'].includes(url.protocol) && !url.username && !url.password } catch { return false }
}

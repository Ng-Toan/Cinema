export type PublicReview = { id: string; author: string; avatarUrl: string | null; rating: number; comment: string; createdAt: string; editedAt: string | null }
export type ReviewPage = { items: PublicReview[]; summary: { average: number | null; total: number }; page: number; size: number }
export type OwnReview = { review: PublicReview; status: 'VISIBLE' | 'HIDDEN'; moderationReason: string | null; moderatedAt: string | null; version: string }
export type Personal = { eligibility: 'ELIGIBLE' | 'WAITING_FOR_END' | 'NO_ELIGIBLE_TICKET'; eligibleAt: string | null; own: OwnReview | null }
export type AdminReview = OwnReview & { movieId: string; movieTitle: string; moderator: string | null }
export const reviewDate = (value: string) => new Date(value).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })
export const reviewTrim = (value: string) => value.replace(/\r\n?/g, '\n').trim()
export const reviewError = (error: unknown) => (error as { response?: { data?: { message?: string } } })?.response?.data?.message || 'Chưa thể xác nhận kết quả. Hãy tải lại đánh giá trước khi thử tiếp.'

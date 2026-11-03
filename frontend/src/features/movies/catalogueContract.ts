import { z } from 'zod'
import type { Movie, ReviewPage, ShowDay } from './catalogueTypes'
// Runtime checks for the proposed frontend DTO. Do not coerce numeric bigint IDs.
const id = z.string().regex(/^[1-9][0-9]*$/)
export const movieContract: z.ZodType<Movie> = z.object({ id, title: z.string().min(1), tagline: z.string(), description: z.string(), posterUrl: z.string().min(1), durationMinutes: z.number().int().positive(), ageRating: z.string(), genres: z.array(z.string()), releaseDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/), status: z.enum(['now', 'soon', 'unscheduled']), language: z.string(), trailerUrl: z.string().optional() })
export const moviesContract = z.array(movieContract)
export const scheduleContract: z.ZodType<ShowDay[]> = z.array(z.object({ date: z.string(), state: z.enum(['OPEN', 'UNRELEASED', 'NO_SHOWS']), showtimes: z.array(z.object({ id, movieId: id, room: z.string(), startAt: z.iso.datetime(), salesCloseAt: z.iso.datetime(), format: z.string(), status: z.enum(['AVAILABLE', 'SOLD_OUT', 'SALES_CLOSED']) })) }))
export const reviewsContract: z.ZodType<ReviewPage> = z.object({ items: z.array(z.object({ id: z.string(), author: z.string(), rating: z.number().int().min(1).max(5), text: z.string(), createdAt: z.string() })), average: z.number().min(0).max(5), total: z.number().int().nonnegative(), page: z.number().int().positive(), pages: z.number().int().positive() })
export function decodeCatalogue<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data)
  if (!result.success) throw new Error('Dữ liệu API chưa khớp contract frontend đề xuất. Vui lòng thử lại sau.')
  return result.data
}

// FRONTEND PROPOSAL — not a backend-confirmed contract.
export type MovieStatus = 'now' | 'soon'
export type Movie = { id: string; title: string; tagline: string; description: string; posterUrl: string; durationMinutes: number; ageRating: string; genres: string[]; releaseDate: string; status: MovieStatus | 'unscheduled'; language: string; trailerUrl?: string; trailerVideoId?: string; director?: string; country?: string; backdropUrl?: string }
export type Showtime = { id: string; movieId: string; room: string; startAt: string; salesCloseAt: string; format: string; status: 'AVAILABLE' | 'SOLD_OUT' | 'SALES_CLOSED' }
export type ShowDay = { date: string; state: 'OPEN' | 'UNRELEASED' | 'NO_SHOWS'; showtimes: Showtime[] }
export type Review = { id: string; author: string; rating: number; text: string; createdAt: string }
export type ReviewPage = { items: Review[]; average: number; total: number; page: number; pages: number }
export interface CatalogueService {
  list(status: MovieStatus | 'all', signal?: AbortSignal, genre?: string): Promise<Movie[]>
  detail(id: string, signal?: AbortSignal): Promise<Movie>
  schedule(movieId: string, signal?: AbortSignal): Promise<ShowDay[]>
  reviews(movieId: string, page: number, signal?: AbortSignal): Promise<ReviewPage>
}

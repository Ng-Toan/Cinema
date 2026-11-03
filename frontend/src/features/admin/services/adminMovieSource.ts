import { realAuth } from '../../auth/realSession'
export const movieSource = import.meta.env.VITE_CINEMA_ADMIN_MOVIE_SOURCE ?? (realAuth ? 'api' : 'mock')
if (!['api', 'mock'].includes(movieSource)) throw new Error('Nguồn phim Admin không hợp lệ.')

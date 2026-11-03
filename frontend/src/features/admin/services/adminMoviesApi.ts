import { apiClient } from '../../../shared/api/client'
import { authenticatedPost } from '../../auth/realSession'
export const adminMoviesApi = {
 async list(params: object, signal?: AbortSignal) { return (await apiClient.get('/api/admin/movies', { params, signal })).data },
 async detail(id: string, signal?: AbortSignal) { return (await apiClient.get('/api/admin/movies/' + id, { signal })).data },
 async genres(signal?: AbortSignal) { return (await apiClient.get('/api/admin/genres', { signal })).data },
 save(id: string | undefined, input: unknown) { return authenticatedPost('/api/admin/movies' + (id ? '/' + id : ''), input, id ? 'PATCH' : 'POST') },
 remove(id: string, version: string) { return authenticatedPost('/api/admin/movies/' + id + '?version=' + encodeURIComponent(version), undefined, 'DELETE') },
 upload(file: File) { const form = new FormData(); form.append('file', file); return authenticatedPost<{key:string}>('/api/admin/movie-assets', form) },
}

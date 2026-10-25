import { apiClient } from '../../shared/api/client'
import { dataSource, mockSettings } from '../../shared/data/config'
import { createMockCatalogue } from './mockCatalogue'
import type { CatalogueService, MovieStatus } from './catalogueTypes'
import { decodeCatalogue, movieContract, moviesContract, reviewsContract, scheduleContract } from './catalogueContract'
// Proposed frontend contract/endpoints only; replace mapping when backend confirms it.
const root = import.meta.env.VITE_CATALOGUE_API_ROOT || '/api/public'
const apiCatalogue: CatalogueService = {
  list: async (status, signal) => decodeCatalogue(moviesContract, (await apiClient.get(`${root}/movies`, { params: { status }, signal })).data),
  detail: async (id, signal) => decodeCatalogue(movieContract, (await apiClient.get(`${root}/movies/${encodeURIComponent(id)}`, { signal })).data),
  schedule: async (id, signal) => decodeCatalogue(scheduleContract, (await apiClient.get(`${root}/movies/${encodeURIComponent(id)}/showtimes`, { signal })).data),
  reviews: async (id, page, signal) => decodeCatalogue(reviewsContract, (await apiClient.get(`${root}/movies/${encodeURIComponent(id)}/reviews`, { params: { page }, signal })).data),
}
// An API error is NEVER retried against mock data.
export const catalogueApi: CatalogueService = dataSource === 'mock' ? createMockCatalogue(mockSettings) : apiCatalogue
export const movieQueryKey = (status: MovieStatus) => ['movies', dataSource, mockSettings, status] as const

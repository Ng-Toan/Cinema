import { dataSource } from '../../shared/data/config'
export const catalogueSource = import.meta.env.VITE_CINEMA_CATALOGUE_SOURCE ?? dataSource
if (!['mock','api'].includes(catalogueSource)) throw new Error('Nguồn catalogue không hợp lệ.')

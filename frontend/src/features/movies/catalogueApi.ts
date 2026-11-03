import { apiClient } from '../../shared/api/client'
import { mockSettings } from '../../shared/data/config'
import { catalogueSource } from './catalogueSource'
import { createMockCatalogue } from './mockCatalogue'
import type { CatalogueService, Movie, MovieStatus } from './catalogueTypes'
import { z } from 'zod'
import { decodeCatalogue } from './catalogueContract'
const dto = z.object({id:z.string().regex(/^[1-9][0-9]*$/),title:z.string(),description:z.string(),durationMinutes:z.number().int().positive(),ageRating:z.string(),releaseDate:z.string().regex(/^\d{4}-\d{2}-\d{2}$/),genres:z.array(z.object({id:z.string(),name:z.string()})),posterUrl:z.string().nullable(),backdropUrl:z.string().nullable(),director:z.string().nullable(),country:z.string().nullable(),language:z.string().nullable(),trailerVideoId:z.string().regex(/^[A-Za-z0-9_-]{11}$/).nullable(),status:z.enum(['now','soon','unscheduled'])})
function movie(raw: unknown): Movie {const m=decodeCatalogue(dto,raw);return {...m,tagline:'',genres:m.genres.map(g=>g.name),language:m.language||'',director:m.director||undefined,country:m.country||undefined,backdropUrl:asset(m.backdropUrl),posterUrl:asset(m.posterUrl)||'',trailerVideoId:m.trailerVideoId||undefined}}
function asset(path:string|null){return path?new URL(path,import.meta.env.VITE_API_BASE_URL||window.location.origin).href:undefined}
const apiCatalogue: CatalogueService = {
 list:async(status,signal,genre)=>{const movies:Movie[]=[];let page=0,total=1;while(movies.length<total){const response=await apiClient.get('/api/movies',{params:{status:status==='all'?undefined:status,page,size:100,genre:genre||undefined},signal});total=response.data.total;movies.push(...response.data.items.map(movie));page++;if(!response.data.items.length)break;}return movies},
 detail:async(id,signal)=>movie((await apiClient.get('/api/movies/'+encodeURIComponent(id),{signal})).data),
 schedule:async()=>[],
 reviews:async()=>({items:[],average:0,total:0,page:1,pages:1}),
}
export const catalogueApi: CatalogueService = catalogueSource === 'mock' ? createMockCatalogue(mockSettings) : apiCatalogue
export const movieQueryKey = (status: MovieStatus) => ['movies', catalogueSource, mockSettings, status] as const

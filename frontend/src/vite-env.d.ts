/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_CINEMA_ADMIN_MOVIE_SOURCE?: 'mock' | 'api'
  readonly VITE_CINEMA_CATALOGUE_SOURCE?: 'mock' | 'api'
  readonly VITE_API_BASE_URL?: string
  readonly VITE_CINEMA_DATA_SOURCE?: 'mock' | 'api'
  readonly VITE_CINEMA_ADMIN_DATA_SOURCE?: 'mock' | 'api'
  readonly VITE_CATALOGUE_API_ROOT?: string
  readonly VITE_CINEMA_CHAT_ENABLED?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL?: string
  readonly VITE_CINEMA_DATA_SOURCE?: 'mock' | 'api'
  readonly VITE_CINEMA_ADMIN_DATA_SOURCE?: 'mock' | 'api'
  readonly VITE_CATALOGUE_API_ROOT?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

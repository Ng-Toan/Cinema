// Explicit test defaults override local Vite configuration and inherited shell values.
// Each API suite overrides the sources it exercises after these defaults.
export const testEnvironment = {
 VITE_CINEMA_DATA_SOURCE:'mock', VITE_CINEMA_CATALOGUE_SOURCE:'mock',
 VITE_CINEMA_ADMIN_DATA_SOURCE:'mock', VITE_CINEMA_ADMIN_ACCOUNT_SOURCE:'mock',
 VITE_CINEMA_ADMIN_MOVIE_SOURCE:'mock', VITE_API_BASE_URL:'',
 VITE_CINEMA_CHAT_ENABLED:'false',
}

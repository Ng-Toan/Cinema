import { realAuth } from '../../auth/realSession'
export const accountSource = import.meta.env.VITE_CINEMA_ADMIN_ACCOUNT_SOURCE ?? (realAuth || import.meta.env.VITE_CINEMA_ADMIN_DATA_SOURCE === 'api' ? 'api' : 'mock')

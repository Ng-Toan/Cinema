import { createContext } from 'react'

export const PageRefreshContext = createContext({ refresh: () => {}, refreshing: false })

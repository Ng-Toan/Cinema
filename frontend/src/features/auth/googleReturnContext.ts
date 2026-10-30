import { createContext } from 'react'
import type { useGoogleReturn } from './useGoogleReturn'
export const GoogleReturnContext = createContext<ReturnType<typeof useGoogleReturn> | null>(null)

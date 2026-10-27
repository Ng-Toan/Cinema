import { AuthStatus } from '../../features/auth/AuthStatus'
import { useEffect, type ReactNode } from 'react'
import { customerService } from '../../features/customer/customerService'
import { restoreSession } from '../../features/auth/realSession'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const queryClient = new QueryClient()

export function AppProviders({ children }: { children: ReactNode }) {
  useEffect(() => {
    restoreSession()
    const clear = () => { queryClient.clear(); customerService.clear() }
    window.addEventListener('cinema:private-clear', clear)
    return () => window.removeEventListener('cinema:private-clear', clear)
  }, [])
  return (
    <QueryClientProvider client={queryClient}>
      <AuthStatus />{children}
    </QueryClientProvider>
  )
}

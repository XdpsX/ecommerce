import { SessionState, useSession } from '@/features/auth'
import { Navigate, useSearch } from '@tanstack/react-router'
import { type ReactNode } from 'react'

export function RequireGuest({ children }: { children: ReactNode }) {
  const { status } = useSession()
  const { returnTo } = useSearch({ from: '/login' })
  if (status === 'loading' || status === 'unavailable') return <SessionState />
  if (status === 'authenticated')
    return <Navigate to={returnTo ?? '/'} replace />

  return children
}

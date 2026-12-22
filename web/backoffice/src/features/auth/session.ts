import { createContext, useContext } from 'react'

export type SessionStatus =
  'loading' | 'authenticated' | 'unauthenticated' | 'unavailable'
export type SessionContextValue = {
  status: SessionStatus
  hasSessionSnapshot: boolean
  sessionExpired: boolean
  subject: string | undefined
  displayName: string | undefined
  username: string | undefined
  logoutPending: boolean
  logoutFailed: boolean
  logout: () => Promise<void>
  retry: () => void
}
export const SessionContext = createContext<SessionContextValue | null>(null)
export function useSession() {
  const value = useContext(SessionContext)
  if (!value) throw new Error('SessionProvider is required')

  return value
}

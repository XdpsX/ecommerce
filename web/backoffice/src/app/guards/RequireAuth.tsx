import { SessionState, useSession } from '@/features/auth'
import { getSafeReturnPath } from '@/shared/lib/returnPath'
import { Navigate, useLocation } from '@tanstack/react-router'
import { type ReactNode, useMemo } from 'react'

export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, hasSessionSnapshot, subject } = useSession()
  const location = useLocation()
  const search = useMemo(() => {
    const returnTo = getSafeReturnPath(location.href)

    return returnTo === '/' ? {} : { returnTo }
  }, [location.href])
  if (status === 'loading') {
    return <SessionState />
  }
  if (status === 'unavailable' && !hasSessionSnapshot) return <SessionState />
  if (status === 'unauthenticated') {
    if (location.pathname === '/login') return null

    // Protected editors unmount on expiry, so their discard guards cannot resolve.
    return <Navigate to="/login" search={search} replace ignoreBlocker />
  }

  const unavailable = status === 'unavailable'

  return (
    <>
      <div hidden={!unavailable}>
        <SessionState compact />
      </div>
      <div key={subject} inert={unavailable} aria-busy={unavailable}>
        {children}
      </div>
    </>
  )
}

import { SessionState, useSession } from '@/features/auth'
import {
  authorizationUrl,
  beginAuthorization,
  hasPendingAuthorizationAttempt,
} from '@/features/auth/authorization'
import { getSafeReturnPath } from '@/shared/lib/returnPath'
import { Navigate, useLocation } from '@tanstack/react-router'
import { useNavigate } from '@tanstack/react-router'
import { useTheme } from 'next-themes'
import { type ReactNode, useEffect, useMemo } from 'react'
import { useTranslation } from 'react-i18next'

export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, hasSessionSnapshot, sessionExpired, subject } = useSession()
  const location = useLocation()
  const navigate = useNavigate()
  const { i18n } = useTranslation()
  const { theme } = useTheme()
  const attemptPending =
    status === 'unauthenticated' && hasPendingAuthorizationAttempt()
  const search = useMemo(() => {
    const returnTo = getSafeReturnPath(location.href)

    return returnTo === '/' ? {} : { returnTo }
  }, [location.href])
  useEffect(() => {
    if (status !== 'unauthenticated' || sessionExpired || attemptPending) return
    if (
      !beginAuthorization(
        authorizationUrl(
          search.returnTo ?? '/',
          i18n.resolvedLanguage?.toLowerCase().startsWith('vi') ? 'vi' : 'en',
          theme === 'dark' ? 'dark' : 'light',
        ),
        false,
      )
    ) {
      void navigate({
        to: '/login',
        search: { ...search, retry: true },
        replace: true,
        ignoreBlocker: true,
      })
    }
  }, [
    attemptPending,
    i18n.resolvedLanguage,
    navigate,
    search,
    sessionExpired,
    status,
    theme,
  ])
  useEffect(() => {
    function handlePageShow(event: PageTransitionEvent) {
      if (!event.persisted) return
      if (status !== 'unauthenticated') return
      const attemptPending = hasPendingAuthorizationAttempt()
      if (!sessionExpired && !attemptPending) return

      void navigate({
        to: '/login',
        search: {
          ...search,
          ...(sessionExpired ? { error: 'expired' as const } : { retry: true }),
        },
        replace: true,
        ignoreBlocker: true,
      })
    }

    window.addEventListener('pageshow', handlePageShow)

    return () => window.removeEventListener('pageshow', handlePageShow)
  }, [navigate, search, sessionExpired, status])

  if (status === 'loading') {
    return <SessionState />
  }
  if (status === 'unavailable' && !hasSessionSnapshot) return <SessionState />
  if (status === 'unauthenticated') {
    if (location.pathname === '/login') return null

    if (sessionExpired || attemptPending) {
      return (
        <Navigate
          to="/login"
          search={{
            ...search,
            ...(sessionExpired
              ? { error: 'expired' as const }
              : { retry: true }),
          }}
          replace
          ignoreBlocker
        />
      )
    }

    return <SessionState />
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

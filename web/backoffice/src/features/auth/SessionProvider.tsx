import { clearPendingAuthorizationAttempt } from './authorization'
import { SessionContext, type SessionStatus } from './session'
import {
  advanceSessionGeneration,
  ApiError,
  onUnauthorized,
} from '@/shared/api/client'
import { getCsrf, getSession } from '@/shared/api/generated/backoffice'
import type { GetSession200 } from '@/shared/api/generated/model'
import {
  approveCurrentNavigation,
  confirmPendingNavigation,
} from '@/shared/lib/navigationGuard'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { type ReactNode, useCallback, useEffect, useRef, useState } from 'react'

async function loadSession({
  signal,
}: {
  signal: AbortSignal
}): Promise<GetSession200 | null> {
  advanceSessionGeneration()
  try {
    const result = await getSession(undefined, signal)
    if (
      !result ||
      typeof result.subject !== 'string' ||
      !/^[0-9a-f-]{36}$/i.test(result.subject)
    )
      throw new Error('Invalid session')
    if (
      result.displayName !== undefined &&
      (typeof result.displayName !== 'string' ||
        !result.displayName.trim() ||
        [...result.displayName].length > 100)
    ) {
      throw new Error('Invalid session profile')
    }
    if (
      result.username !== undefined &&
      (typeof result.username !== 'string' ||
        !result.username.trim() ||
        [...result.username].length > 100)
    ) {
      throw new Error('Invalid session profile')
    }

    return result
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null
    throw error
  }
}
const sessionOptions = {
  queryKey: ['session'] as const,
  queryFn: loadSession,
  retry: false,
  staleTime: 0,
}
export function SessionProvider({ children }: { children: ReactNode }) {
  const cache = useQueryClient()
  const [logoutPending, setLogoutPending] = useState(false)
  const [logoutFailed, setLogoutFailed] = useState(false)
  const [sessionExpired, setSessionExpired] = useState(false)
  const unauthorizedReconciliation = useRef(false)
  const logoutAttempt = useRef(false)
  const clearSensitive = useCallback(async () => {
    advanceSessionGeneration()
    await cache.cancelQueries({
      predicate: (query) => query.queryKey[0] !== 'session',
    })
    cache.removeQueries({
      predicate: (query) => query.queryKey[0] !== 'session',
    })
  }, [cache])
  const checkSession = useCallback(
    async (context: { signal: AbortSignal }) => {
      const previousSession = cache.getQueryData<GetSession200 | null>([
        'session',
      ])
      const hasPreviousSession = previousSession !== undefined

      const nextSession = await loadSession(context)

      if (previousSession?.subject && !nextSession) setSessionExpired(true)
      else if (nextSession) setSessionExpired(false)

      if (
        !hasPreviousSession ||
        previousSession?.subject !== nextSession?.subject
      ) {
        await clearSensitive()
      }

      return nextSession
    },
    [cache, clearSensitive],
  )
  const session = useQuery({
    ...sessionOptions,
    queryFn: checkSession,
    enabled: !logoutPending,
    refetchOnWindowFocus: 'always',
  })
  const subject = session.data?.subject
  const username =
    typeof session.data?.username === 'string' && session.data.username.trim()
      ? session.data.username
      : undefined
  const displayName =
    typeof session.data?.displayName === 'string' &&
    session.data.displayName.trim()
      ? session.data.displayName
      : undefined
  useEffect(() => {
    if (subject) clearPendingAuthorizationAttempt()
  }, [subject])
  useEffect(() => {
    onUnauthorized(() => {
      if (!unauthorizedReconciliation.current) {
        unauthorizedReconciliation.current = true
        void cache.invalidateQueries({ queryKey: ['session'] }).finally(() => {
          unauthorizedReconciliation.current = false
        })
      }
    })

    return () => onUnauthorized(undefined)
  }, [cache])
  const performLogout = async () => {
    if (logoutAttempt.current || logoutPending) return
    logoutAttempt.current = true
    const navigationAllowed = await confirmPendingNavigation().catch(
      () => false,
    )
    if (!navigationAllowed) {
      logoutAttempt.current = false

      return
    }

    setLogoutPending(true)
    setLogoutFailed(false)
    try {
      const csrf = await getCsrf()
      if (csrf.headerName !== 'X-CSRF-TOKEN' || !csrf.token)
        throw new Error('Invalid logout CSRF response')
      await clearSensitive()
      const form = document.createElement('form')
      form.method = 'post'
      form.action = '/bff/logout'
      form.hidden = true
      const token = document.createElement('input')
      token.type = 'hidden'
      token.name = '_csrf'
      token.value = csrf.token
      form.append(token)
      document.body.append(form)
      const restoreProtection = approveCurrentNavigation()
      try {
        form.submit()
      } catch (error) {
        restoreProtection()
        throw error
      }
    } catch {
      setLogoutFailed(true)
      setLogoutPending(false)
      logoutAttempt.current = false
    }
  }
  const status: SessionStatus = session.isPending
    ? 'loading'
    : session.isError
      ? 'unavailable'
      : session.data
        ? 'authenticated'
        : 'unauthenticated'

  return (
    <SessionContext.Provider
      value={{
        status,
        hasSessionSnapshot: Boolean(session.data?.subject),
        sessionExpired,
        subject,
        displayName,
        username,
        logoutPending,
        logoutFailed,
        logout: performLogout,
        retry: () => {
          void session.refetch()
        },
      }}
    >
      {children}
    </SessionContext.Provider>
  )
}

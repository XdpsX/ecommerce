import { TestQueryProvider } from './TestQueryProvider'
import {
  SessionContext,
  type SessionContextValue,
} from '@/features/auth/session'
import {
  createMemoryHistory,
  createRootRoute,
  createRouter,
  RouterContextProvider,
} from '@tanstack/react-router'
import { render } from '@testing-library/react'
import type { ReactNode } from 'react'

export const testSession: SessionContextValue = {
  status: 'authenticated',
  hasSessionSnapshot: true,
  sessionExpired: false,
  subject: '11111111-1111-4111-8111-111111111111',
  displayName: undefined,
  username: undefined,
  logoutPending: false,
  logoutFailed: false,
  logout: () => Promise.resolve(),
  retry: () => undefined,
}

export function renderWithRouter(ui: ReactNode) {
  const rootRoute = createRootRoute({ component: () => ui })
  const router = createRouter({
    routeTree: rootRoute,
    history: createMemoryHistory({ initialEntries: ['/'] }),
  })
  const rendered = render(
    <SessionContext.Provider value={testSession}>
      <RouterContextProvider router={router}>{ui}</RouterContextProvider>
    </SessionContext.Provider>,
    { wrapper: TestQueryProvider },
  )

  return { ...rendered, router }
}

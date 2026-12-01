import { BrandRoute } from './BrandRoutes'
import { CategoryListRoute, CategoryStructureRoute } from './CategoryRoutes'
import { NotFound, RouteError } from './RouteStates'
import { createAppHistory } from '@/app/config/router'
import { RequireAuth } from '@/app/guards/RequireAuth'
import { RequireGuest } from '@/app/guards/RequireGuest'
import { AppShell } from '@/app/layout/AppShell'
import { LoginPage } from '@/features/auth/pages/LoginPage'
import { validateBrandSearch } from '@/features/brands/model/brandSearch'
import { validateCategorySearch } from '@/features/categories/model/categorySearch'
import { HomePage } from '@/features/home/pages/HomePage'
import { getSafeReturnPath } from '@/shared/lib/returnPath'
import {
  createRootRoute,
  createRoute,
  createRouter,
} from '@tanstack/react-router'

const rootRoute = createRootRoute({
  component: AppShell,
  errorComponent: RouteError,
  notFoundComponent: NotFound,
})

const indexRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/',
  component: () => (
    <RequireAuth>
      <HomePage />
    </RequireAuth>
  ),
})

const loginRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/login',
  validateSearch: (
    search: Record<string, unknown>,
  ): {
    returnTo?: string
    error?: string
    logout?: 'complete' | 'unconfirmed'
  } => {
    const returnTo = getSafeReturnPath(search.returnTo)

    return {
      ...(returnTo !== '/' ? { returnTo } : {}),
      ...(search.error === 'authentication' ? { error: 'authentication' } : {}),
      ...(search.logout === 'complete' || search.logout === 'unconfirmed'
        ? { logout: search.logout }
        : {}),
    }
  },
  component: () => (
    <RequireGuest>
      <LoginPage />
    </RequireGuest>
  ),
})

const categoryListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/categories',
  validateSearch: (search: Record<string, unknown>) =>
    validateCategorySearch(search),
  component: CategoryListRoute,
})

const categoryStructureRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/categories/structure',
  component: CategoryStructureRoute,
})

const brandRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/brands',
  validateSearch: (search: Record<string, unknown>) =>
    validateBrandSearch(search),
  component: BrandRoute,
})

const routeTree = rootRoute.addChildren([
  indexRoute,
  categoryListRoute,
  categoryStructureRoute,
  brandRoute,
  loginRoute,
])

export function createAppRouter(initialPath?: string) {
  return createRouter({ routeTree, history: createAppHistory(initialPath) })
}

declare module '@tanstack/react-router' {
  interface Register {
    router: ReturnType<typeof createAppRouter>
  }
}

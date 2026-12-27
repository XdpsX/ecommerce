import { AfterSalesRoute } from './AfterSalesRoutes'
import { BrandRoute } from './BrandRoutes'
import { CategoryListRoute, CategoryStructureRoute } from './CategoryRoutes'
import { InventoryRoute } from './InventoryRoutes'
import { OrderRoute } from './OrderRoutes'
import {
  ProductCreateRoute,
  ProductDetailRoute,
  ProductEditRoute,
  ProductListRoute,
} from './ProductRoutes'
import { NotFound, RouteError } from './RouteStates'
import { ShopProfileRoute } from './ShopProfileRoute'
import { ShopRoute } from './ShopRoutes'
import {
  VariantOptionDetailRoute,
  VariantOptionListRoute,
} from './VariantOptionRoutes'
import { createAppHistory } from '@/app/config/router'
import { RequireAuth } from '@/app/guards/RequireAuth'
import { RequireGuest } from '@/app/guards/RequireGuest'
import { AppShell } from '@/app/layout/AppShell'
import { validateAfterSalesSearch } from '@/features/after-sales/model/search'
import { LoginPage } from '@/features/auth/pages/LoginPage'
import { validateBrandSearch } from '@/features/brands/model/brandSearch'
import { validateCategorySearch } from '@/features/categories/model/categorySearch'
import { HomePage } from '@/features/home/pages/HomePage'
import {
  validateInventoryDetailSearch,
  validateInventorySearch,
} from '@/features/inventory/model/search'
import { validateOrderSearch } from '@/features/orders/model/search'
import { validateProductSearch } from '@/features/products/model/productSearch'
import {
  DefaultWorkspaceRoute,
  WorkspaceAccess,
} from '@/features/shops/components/WorkspaceAccess'
import { validateShopSearch } from '@/features/shops/model/shopSearch'
import { ShopWorkspacePage } from '@/features/shops/pages/ShopWorkspacePage'
import { validateVariantOptionSearch } from '@/features/variant-options/model/variantOptionSearch'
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
      <DefaultWorkspaceRoute>
        <HomePage />
      </DefaultWorkspaceRoute>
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
    retry?: boolean
  } => {
    const returnTo = getSafeReturnPath(search.returnTo)

    return {
      ...(returnTo !== '/' ? { returnTo } : {}),
      ...(search.error === 'authentication' ? { error: 'authentication' } : {}),
      ...(search.error === 'expired' ? { error: 'expired' } : {}),
      ...(search.retry === true ? { retry: true } : {}),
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
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="categoryRead">
        <CategoryListRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const categoryStructureRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/categories/structure',
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability={['categoryRead', 'categoryWrite']}>
        <CategoryStructureRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const brandRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/brands',
  validateSearch: (search: Record<string, unknown>) =>
    validateBrandSearch(search),
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="brandRead">
        <BrandRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const shopRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/platform/shops',
  validateSearch: (search: Record<string, unknown>) =>
    validateShopSearch(search),
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="shopRegistryRead">
        <ShopRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const ownerShopsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops',
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="shopRead">
        <ShopWorkspacePage />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const shopProfileRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/profile',
  component: ShopProfileRoute,
})

const inventoryListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/inventory',
  validateSearch: (search: Record<string, unknown>) =>
    validateInventorySearch(search),
  component: () => (
    <RequireAuth>
      <InventoryRoute />
    </RequireAuth>
  ),
})

const inventoryDetailRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/inventory/$skuId',
  validateSearch: (search: Record<string, unknown>) =>
    validateInventoryDetailSearch(search),
  component: () => (
    <RequireAuth>
      <InventoryRoute />
    </RequireAuth>
  ),
})
const afterSalesListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/after-sales',
  validateSearch: (search: Record<string, unknown>) =>
    validateAfterSalesSearch(search),
  component: () => (
    <RequireAuth>
      <AfterSalesRoute />
    </RequireAuth>
  ),
})

const afterSalesDetailRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/after-sales/$caseId',
  validateSearch: (search: Record<string, unknown>) =>
    validateAfterSalesSearch(search),
  component: () => (
    <RequireAuth>
      <AfterSalesRoute />
    </RequireAuth>
  ),
})

const orderListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/orders',
  validateSearch: (search: Record<string, unknown>) =>
    validateOrderSearch(search),
  component: () => (
    <RequireAuth>
      <OrderRoute />
    </RequireAuth>
  ),
})

const orderDetailRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/orders/$orderId',
  validateSearch: (search: Record<string, unknown>) =>
    validateOrderSearch(search),
  component: () => (
    <RequireAuth>
      <OrderRoute />
    </RequireAuth>
  ),
})

const productListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/products',
  validateSearch: (search: Record<string, unknown>) =>
    validateProductSearch(search),
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="productRead">
        <ProductListRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const productDetailRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/products/$productId',
  validateSearch: (search: Record<string, unknown>) =>
    validateProductSearch(search),
  component: () => (
    <RequireAuth>
      <ProductDetailRoute />
    </RequireAuth>
  ),
})

const productCreateRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/products/new',
  validateSearch: (search: Record<string, unknown>) =>
    validateProductSearch(search),
  component: () => (
    <RequireAuth>
      <ProductCreateRoute />
    </RequireAuth>
  ),
})

const productEditRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/shops/$shopId/products/$productId/edit',
  validateSearch: (search: Record<string, unknown>) =>
    validateProductSearch(search),
  component: () => (
    <RequireAuth>
      <ProductEditRoute />
    </RequireAuth>
  ),
})

const variantOptionListRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/variant-options',
  validateSearch: (search: Record<string, unknown>) =>
    validateVariantOptionSearch(search),
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="variantOptionRead">
        <VariantOptionListRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const variantOptionDetailRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/variant-options/$optionId',
  validateSearch: (search: Record<string, unknown>) =>
    validateVariantOptionSearch(search),
  component: () => (
    <RequireAuth>
      <WorkspaceAccess capability="variantOptionRead">
        <VariantOptionDetailRoute />
      </WorkspaceAccess>
    </RequireAuth>
  ),
})

const routeTree = rootRoute.addChildren([
  indexRoute,
  categoryListRoute,
  categoryStructureRoute,
  brandRoute,
  shopRoute,
  ownerShopsRoute,
  shopProfileRoute,
  afterSalesListRoute,
  afterSalesDetailRoute,
  orderListRoute,
  orderDetailRoute,
  inventoryListRoute,
  inventoryDetailRoute,
  productListRoute,
  productCreateRoute,
  productDetailRoute,
  productEditRoute,
  variantOptionListRoute,
  variantOptionDetailRoute,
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

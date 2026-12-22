import { RequireAuth } from '@/app/guards/RequireAuth'
import { lazy, Suspense } from 'react'

const ShopListPage = lazy(() =>
  import('@/features/shops/pages/ShopListPage').then((module) => ({
    default: module.ShopListPage,
  })),
)

export function ShopRoute() {
  return (
    <RequireAuth>
      <Suspense
        fallback={
          <div className="grid gap-2.5" role="status">
            <span className="h-11 animate-pulse rounded-md bg-muted" />
            <span className="h-11 w-[88%] animate-pulse rounded-md bg-muted" />
          </div>
        }
      >
        <ShopListPage />
      </Suspense>
    </RequireAuth>
  )
}

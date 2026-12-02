import { RequireAuth } from '@/app/guards/RequireAuth'
import { lazy, Suspense } from 'react'

const VariantOptionListPage = lazy(() =>
  import('@/features/variant-options/pages/VariantOptionListPage').then(
    (module) => ({
      default: module.VariantOptionListPage,
    }),
  ),
)
const VariantOptionDetailPage = lazy(() =>
  import('@/features/variant-options/pages/VariantOptionDetailPage').then(
    (module) => ({
      default: module.VariantOptionDetailPage,
    }),
  ),
)

export function VariantOptionListRoute() {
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
        <VariantOptionListPage />
      </Suspense>
    </RequireAuth>
  )
}

export function VariantOptionDetailRoute() {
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
        <VariantOptionDetailPage />
      </Suspense>
    </RequireAuth>
  )
}

import { RequireAuth } from '@/app/guards/RequireAuth'
import { lazy, Suspense } from 'react'

const BrandListPage = lazy(() =>
  import('@/features/brands/pages/BrandListPage').then((module) => ({
    default: module.BrandListPage,
  })),
)

export function BrandRoute() {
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
        <BrandListPage />
      </Suspense>
    </RequireAuth>
  )
}

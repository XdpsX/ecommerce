import { RequireAuth } from '@/app/guards/RequireAuth'
import { lazy, Suspense } from 'react'

const CategoryListPage = lazy(() =>
  import('@/features/categories/pages/CategoryListPage').then((module) => ({
    default: module.CategoryListPage,
  })),
)
const CategoryStructurePage = lazy(() =>
  import('@/features/categories/pages/CategoryStructurePage').then(
    (module) => ({
      default: module.CategoryStructurePage,
    }),
  ),
)

function CategoryRoute({ children }: { children: React.ReactNode }) {
  return (
    <RequireAuth>
      <Suspense
        fallback={
          <div className="grid gap-2.5" role="status">
            <span className="h-11 animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
            <span className="h-11 w-[88%] animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
            <span className="h-11 w-[72%] animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
          </div>
        }
      >
        {children}
      </Suspense>
    </RequireAuth>
  )
}

export function CategoryListRoute() {
  return (
    <CategoryRoute>
      <CategoryListPage />
    </CategoryRoute>
  )
}

export function CategoryStructureRoute() {
  return (
    <CategoryRoute>
      <CategoryStructurePage />
    </CategoryRoute>
  )
}

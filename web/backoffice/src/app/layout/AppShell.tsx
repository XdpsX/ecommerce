import { AppHeader } from './components/AppHeader'
import { AppSidebar } from './components/AppSidebar'
import { useSession } from '@/features/auth/session'
import { Alert, AlertDescription } from '@/shared/components/ui/alert'
import { cn } from '@/shared/utils'
import { Outlet, useRouterState } from '@tanstack/react-router'
import { ChevronRight } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

const sidebarStorageKey = 'backoffice.sidebar.collapsed'

export function AppShell() {
  const { t } = useTranslation('common')
  const { t: brandT } = useTranslation('brands')
  const { t: shopT } = useTranslation('shops')
  const { t: variantOptionT } = useTranslation('variantOptions')
  const path = useRouterState({ select: (state) => state.location.pathname })
  const { logoutFailed, status, hasSessionSnapshot } = useSession()
  const { t: authT } = useTranslation('auth')
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => {
    try {
      return window.localStorage.getItem(sidebarStorageKey) === 'true'
    } catch {
      return false
    }
  })
  const hasProtectedSession =
    status === 'authenticated' ||
    (status === 'unavailable' && hasSessionSnapshot)
  const breadcrumbLabels =
    path === '/'
      ? [t('navigation.dashboard')]
      : path.startsWith('/categories/structure')
        ? [t('navigation.catalog'), t('navigation.categoryStructure')]
        : path.startsWith('/categories')
          ? [t('navigation.catalog'), t('navigation.categories')]
          : path.startsWith('/brands')
            ? [t('navigation.catalog'), brandT('list.title')]
            : path.startsWith('/variant-options')
              ? [t('navigation.catalog'), variantOptionT('list.title')]
              : path.startsWith('/platform/shops')
                ? [shopT('list.title')]
                : []

  useEffect(() => {
    try {
      window.localStorage.setItem(sidebarStorageKey, String(sidebarCollapsed))
    } catch {
      // The navigation remains usable when layout preference storage is blocked.
    }
  }, [sidebarCollapsed])

  return (
    <div
      className={cn(
        'flex min-h-screen flex-col bg-background text-foreground',
        hasProtectedSession &&
          'grid grid-cols-[14.5rem_minmax(0,1fr)] max-[68.75rem]:grid-cols-[13.25rem_minmax(0,1fr)] max-[47.5rem]:flex',
        hasProtectedSession &&
          sidebarCollapsed &&
          'grid-cols-[4.75rem_minmax(0,1fr)]',
        hasProtectedSession &&
          sidebarCollapsed &&
          'max-[68.75rem]:grid-cols-[4.75rem_minmax(0,1fr)]',
      )}
    >
      <a
        className="fixed top-3 left-3 z-[60] -translate-y-[150%] rounded-md bg-primary px-3.5 py-2.5 text-primary-foreground focus:translate-y-0"
        href="#main-content"
      >
        {t('app.skipContent')}
      </a>
      {hasProtectedSession && (
        <AppSidebar
          collapsed={sidebarCollapsed}
          onToggle={() => setSidebarCollapsed((collapsed) => !collapsed)}
        />
      )}
      <div className="flex min-h-screen min-w-0 flex-col">
        <AppHeader />
        <main
          id="main-content"
          className="mx-auto w-full max-w-[93.75rem] min-w-0 flex-1 px-10 pt-10 pb-12 max-[68.75rem]:px-6 max-[47.5rem]:px-4 max-[47.5rem]:pt-[1.6875rem] min-[100rem]:px-12 min-[100rem]:pt-12"
          tabIndex={-1}
        >
          {logoutFailed && (
            <Alert variant="destructive" className="mb-5">
              <AlertDescription>
                {authT('session.logoutFailed')}
              </AlertDescription>
            </Alert>
          )}
          {hasProtectedSession && breadcrumbLabels.length > 0 && (
            <nav aria-label={t('navigation.breadcrumbs')} className="mb-5">
              <ol className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-[0.8125rem] text-muted-foreground">
                {breadcrumbLabels.map((label, index) => (
                  <li className="flex min-w-0 items-center gap-2" key={label}>
                    {index > 0 && (
                      <ChevronRight
                        aria-hidden="true"
                        className="size-3.5 shrink-0"
                      />
                    )}
                    <span
                      aria-current={
                        index === breadcrumbLabels.length - 1
                          ? 'page'
                          : undefined
                      }
                      className={cn(
                        'min-w-0 break-words',
                        index === breadcrumbLabels.length - 1 &&
                          'font-medium text-foreground',
                      )}
                    >
                      {label}
                    </span>
                  </li>
                ))}
              </ol>
            </nav>
          )}
          <Outlet />
        </main>
        <footer className="flex min-h-[3.75rem] items-center justify-between gap-4 border-t border-border px-10 text-[0.6875rem] text-muted-foreground max-[68.75rem]:px-6 max-[47.5rem]:px-4 max-[22.5rem]:flex-wrap max-[22.5rem]:pt-3 max-[22.5rem]:pb-3 min-[100rem]:px-12">
          <span>Commerce Backoffice</span>
          <span>{t('app.footerDescription')}</span>
        </footer>
      </div>
    </div>
  )
}

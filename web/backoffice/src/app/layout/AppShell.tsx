import { AppHeader } from './components/AppHeader'
import { AppSidebar } from './components/AppSidebar'
import { useSession } from '@/features/auth/session'
import { Alert, AlertDescription } from '@/shared/components/ui/alert'
import { cn } from '@/shared/utils'
import { Outlet } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

const sidebarStorageKey = 'backoffice.sidebar.collapsed'

export function AppShell() {
  const { t } = useTranslation('common')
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
          'grid grid-cols-[15.5rem_minmax(0,1fr)] max-[47.999rem]:flex',
        hasProtectedSession &&
          sidebarCollapsed &&
          'grid-cols-[4.75rem_minmax(0,1fr)]',
      )}
    >
      <a
        className="fixed top-3 left-3 z-[60] -translate-y-[150%] rounded-md bg-foreground px-3.5 py-2.5 text-white focus:translate-y-0"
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
          className="mx-auto w-[min(100%_-_2rem,74rem)] flex-1 pt-9 pb-12 max-[47.999rem]:w-[min(100%_-_2rem,33.75rem)]"
          tabIndex={-1}
        >
          {logoutFailed && (
            <Alert variant="destructive" className="mb-5">
              <AlertDescription>
                {authT('session.logoutFailed')}
              </AlertDescription>
            </Alert>
          )}
          <Outlet />
        </main>
        <footer className="flex min-h-[3.75rem] items-center justify-between gap-4 border-t border-border px-[max(1.5rem,calc((100vw-74rem)/2))] text-[0.6875rem] text-muted-foreground max-[47.999rem]:px-4 max-[22.5rem]:flex-wrap max-[22.5rem]:pt-3 max-[22.5rem]:pb-3">
          <span>Commerce Backoffice</span>
          <span>{t('app.footerDescription')}</span>
        </footer>
      </div>
    </div>
  )
}

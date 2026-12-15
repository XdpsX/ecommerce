import '@/app/i18n'
import { AppToaster } from './AppToaster'
import { QueryProvider } from './QueryProvider'
import { RouterProvider } from './RouterProvider'
import { resetAuthorizationNavigation } from '@/features/auth/authorization'
import { SessionProvider } from '@/features/auth/SessionProvider'
import { ThemeProvider } from 'next-themes'
import { useEffect } from 'react'

type AppProviderProps = {
  initialPath?: string
}

export function AppProvider({ initialPath }: AppProviderProps) {
  useEffect(() => {
    function handlePageShow(event: PageTransitionEvent) {
      if (event.persisted) resetAuthorizationNavigation()
    }

    window.addEventListener('pageshow', handlePageShow)

    return () => window.removeEventListener('pageshow', handlePageShow)
  }, [])

  return (
    <ThemeProvider
      attribute="class"
      defaultTheme="light"
      disableTransitionOnChange
      enableSystem={false}
      storageKey="backoffice.theme"
      themes={['light', 'dark']}
    >
      <QueryProvider>
        <SessionProvider>
          <AppToaster />
          <RouterProvider {...(initialPath ? { initialPath } : {})} />
        </SessionProvider>
      </QueryProvider>
    </ThemeProvider>
  )
}

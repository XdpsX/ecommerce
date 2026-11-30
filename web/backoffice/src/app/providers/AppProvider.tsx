import '@/app/i18n'
import { AppToaster } from './AppToaster'
import { QueryProvider } from './QueryProvider'
import { RouterProvider } from './RouterProvider'
import { SessionProvider } from '@/features/auth/SessionProvider'

type AppProviderProps = {
  initialPath?: string
}

export function AppProvider({ initialPath }: AppProviderProps) {
  return (
    <QueryProvider>
      <SessionProvider>
        <AppToaster />
        <RouterProvider {...(initialPath ? { initialPath } : {})} />
      </SessionProvider>
    </QueryProvider>
  )
}

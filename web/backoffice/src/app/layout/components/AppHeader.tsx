import { LanguageSwitcher } from './LanguageSwitcher'
import { PrimaryNavigation } from './PrimaryNavigation'
import { ThemeSwitcher } from './ThemeSwitcher'
import { AccountMenu } from '@/features/auth/components/AccountMenu'
import { useSession } from '@/features/auth/session'
import { Button } from '@/shared/components/ui/button'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetTitle,
  SheetTrigger,
} from '@/shared/components/ui/sheet'
import { Link } from '@tanstack/react-router'
import { Menu, Search } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function AppHeader() {
  const [menuOpen, setMenuOpen] = useState(false)
  const { t } = useTranslation('common')
  const session = useSession()
  const authenticated =
    session.status === 'authenticated' ||
    (session.status === 'unavailable' && session.hasSessionSnapshot)

  return (
    <header className="grid min-h-[4.5rem] grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-3 border-b border-border bg-card px-10 py-3 max-[68.75rem]:px-6 max-[47.5rem]:min-h-0 max-[47.5rem]:grid-cols-[auto_minmax(0,1fr)] max-[47.5rem]:gap-x-3 max-[47.5rem]:px-4 max-[47.5rem]:py-3 min-[100rem]:px-12">
      <div className="flex min-w-0 flex-1 items-center gap-4 max-[47.5rem]:contents">
        {authenticated ? (
          <Sheet open={menuOpen} onOpenChange={setMenuOpen}>
            <SheetTrigger
              render={
                <Button
                  aria-label={t(
                    menuOpen ? 'navigation.close' : 'navigation.open',
                  )}
                  className="hidden max-[47.5rem]:col-start-1 max-[47.5rem]:row-start-1 max-[47.5rem]:inline-flex"
                  size="icon"
                  variant="outline"
                />
              }
            >
              <Menu aria-hidden="true" />
            </SheetTrigger>
            <SheetContent
              aria-describedby="mobile-navigation-description"
              className="h-dvh max-h-dvh w-[min(20rem,calc(100vw-2rem))] gap-4 overflow-y-auto overscroll-contain border-border bg-card p-5"
              closeLabel={t('navigation.close')}
              side="left"
            >
              <SheetTitle className="sr-only">
                {t('navigation.label')}
              </SheetTitle>
              <SheetDescription
                className="sr-only"
                id="mobile-navigation-description"
              >
                {t('navigation.label')}
              </SheetDescription>
              <div className="mt-3 inline-flex min-h-11 items-center gap-2.5 px-2 text-[0.9375rem] font-semibold tracking-[-0.02em]">
                <span
                  className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-base font-bold text-primary-foreground"
                  aria-hidden="true"
                >
                  C
                </span>
                <span>Commerce</span>
              </div>
              <PrimaryNavigation
                className="m-0 pt-7"
                onNavigate={() => setMenuOpen(false)}
              />
              <div className="mt-auto border-t border-border pt-4">
                <AccountMenu />
              </div>
            </SheetContent>
          </Sheet>
        ) : (
          <Link
            className="inline-flex min-h-11 items-center gap-2.5 text-sm font-semibold tracking-[-0.02em] max-[47.5rem]:col-start-1 max-[47.5rem]:row-start-1 max-[22.5rem]:gap-[0.4375rem] max-[22.5rem]:text-xs"
            to="/"
            aria-label={t('app.brandLabel')}
          >
            <span
              className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-base font-bold text-primary-foreground max-[22.5rem]:size-[1.875rem]"
              aria-hidden="true"
            >
              C
            </span>
            <span>Commerce</span>
            <span
              className="mx-0.5 h-[1.125rem] w-px bg-border max-[22.5rem]:hidden"
              aria-hidden="true"
            />
            <span className="font-medium text-muted-foreground max-[22.5rem]:hidden">
              {t('app.brandArea')}
            </span>
          </Link>
        )}
        {authenticated && (
          <button
            aria-label={t('app.functionSearchUnavailable')}
            className="flex h-10 max-w-80 min-w-0 flex-1 cursor-not-allowed items-center gap-2 rounded-md border border-input bg-background px-3 text-[0.8125rem] text-muted-foreground opacity-100 disabled:opacity-100 max-[47.5rem]:col-span-2 max-[47.5rem]:row-start-2 max-[47.5rem]:max-w-none"
            disabled
            type="button"
          >
            <Search className="size-4 shrink-0" aria-hidden="true" />
            <span className="truncate">
              {t('app.functionSearchUnavailable')}
            </span>
          </button>
        )}
      </div>
      <div className="ml-auto flex min-w-0 items-center gap-2 max-[47.5rem]:col-start-2 max-[47.5rem]:row-start-1 max-[47.5rem]:gap-1.5">
        <LanguageSwitcher />
        <ThemeSwitcher />
        {authenticated && !menuOpen && (
          <div className="w-64 min-w-0 max-[68.75rem]:w-44 max-[47.5rem]:hidden">
            <AccountMenu />
          </div>
        )}
      </div>
    </header>
  )
}

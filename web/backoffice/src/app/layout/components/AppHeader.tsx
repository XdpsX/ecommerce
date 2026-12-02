import { LanguageSwitcher } from './LanguageSwitcher'
import { PrimaryNavigation } from './PrimaryNavigation'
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
import { useRouterState } from '@tanstack/react-router'
import { Link } from '@tanstack/react-router'
import { Menu } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function AppHeader() {
  const [menuOpen, setMenuOpen] = useState(false)
  const { t } = useTranslation('common')
  const session = useSession()
  const path = useRouterState({ select: (state) => state.location.pathname })
  const authenticated =
    session.status === 'authenticated' ||
    (session.status === 'unavailable' && session.hasSessionSnapshot)
  const pageTitle =
    path === '/categories/structure'
      ? t('navigation.categoryStructure')
      : path.startsWith('/categories')
        ? t('navigation.categories')
        : t('navigation.dashboard')

  return (
    <header className="flex min-h-[4.75rem] items-center gap-4 border-b border-border bg-card px-7 max-[47.999rem]:h-[4.125rem] max-[47.999rem]:min-h-[4.125rem] max-[47.999rem]:px-4 max-[22.5rem]:px-3">
      {authenticated ? (
        <Sheet open={menuOpen} onOpenChange={setMenuOpen}>
          <SheetTrigger
            render={
              <Button
                aria-label={t(
                  menuOpen ? 'navigation.close' : 'navigation.open',
                )}
                className="hidden max-[47.999rem]:inline-flex"
                size="icon"
                variant="outline"
              />
            }
          >
            <Menu aria-hidden="true" />
          </SheetTrigger>
          <SheetContent
            aria-describedby="mobile-navigation-description"
            className="w-[min(20rem,calc(100vw-2rem))] gap-4 border-border bg-card p-5"
            closeLabel={t('navigation.close')}
            side="left"
          >
            <SheetTitle className="sr-only">{t('navigation.label')}</SheetTitle>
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
          </SheetContent>
        </Sheet>
      ) : (
        <Link
          className="inline-flex shrink-0 items-center gap-2.5 text-sm font-semibold tracking-[-0.02em] max-[47.999rem]:gap-[0.4375rem] max-[47.999rem]:text-xs"
          to="/"
          aria-label={t('app.brandLabel')}
        >
          <span
            className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-base font-bold text-primary-foreground max-[47.999rem]:size-[1.875rem]"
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
        <p className="min-w-0 overflow-hidden text-base font-semibold text-ellipsis whitespace-nowrap text-foreground max-[47.999rem]:text-[0.9375rem] max-[22.5rem]:text-[0.8125rem]">
          {pageTitle}
        </p>
      )}
      <div className="ml-auto flex items-center gap-2 max-[22.5rem]:gap-1.5">
        <LanguageSwitcher />
        {authenticated && <AccountMenu />}
      </div>
    </header>
  )
}

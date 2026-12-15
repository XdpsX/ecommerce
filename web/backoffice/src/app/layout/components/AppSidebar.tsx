import { PrimaryNavigation } from './PrimaryNavigation'
import { Button } from '@/shared/components/ui/button'
import { cn } from '@/shared/utils'
import { Link } from '@tanstack/react-router'
import { PanelLeftClose, PanelLeftOpen } from 'lucide-react'
import { useTranslation } from 'react-i18next'

export function AppSidebar({
  collapsed,
  onToggle,
}: {
  collapsed: boolean
  onToggle: () => void
}) {
  const { t } = useTranslation('common')

  return (
    <aside
      className={cn(
        'sticky top-0 z-[1] flex h-screen flex-col border-r border-border bg-sidebar px-4 py-5 max-[47.5rem]:hidden',
        collapsed && 'px-2',
      )}
    >
      <div
        className={cn(
          'flex items-center justify-between gap-1.5',
          collapsed && 'flex-col',
        )}
      >
        <Link
          className={cn(
            'inline-flex min-h-11 items-center gap-2.5 px-2 text-[0.9375rem] font-semibold tracking-[-0.02em]',
            collapsed && 'justify-center px-0',
          )}
          to="/"
          aria-label={t('app.brandLabel')}
        >
          <span
            className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-base font-bold text-primary-foreground"
            aria-hidden="true"
          >
            C
          </span>
          <span className={collapsed ? 'hidden' : undefined}>Commerce</span>
        </Link>
        <Button
          className="shrink-0"
          variant="ghost"
          size="icon"
          aria-label={t(
            collapsed
              ? 'navigation.expandSidebar'
              : 'navigation.collapseSidebar',
          )}
          aria-expanded={!collapsed}
          title={t(
            collapsed
              ? 'navigation.expandSidebar'
              : 'navigation.collapseSidebar',
          )}
          onClick={onToggle}
        >
          {collapsed ? (
            <PanelLeftOpen aria-hidden="true" />
          ) : (
            <PanelLeftClose aria-hidden="true" />
          )}
        </Button>
      </div>
      <PrimaryNavigation
        key={collapsed ? 'collapsed' : 'expanded'}
        className="mt-7 content-start justify-items-stretch"
        collapsed={collapsed}
        onNavigate={() => undefined}
      />
    </aside>
  )
}

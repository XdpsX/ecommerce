import { useSession } from '../session'
import { cn } from '@/shared/utils'
import { Menu } from '@base-ui/react/menu'
import { ChevronDown, CircleUserRound, LogOut } from 'lucide-react'
import { useTranslation } from 'react-i18next'

function initials(value: string) {
  return value.trim().slice(0, 1).toLocaleUpperCase()
}

export function AccountMenu() {
  const session = useSession()
  const { t } = useTranslation('auth')
  const display =
    session.displayName ?? session.username ?? t('account.administrator')
  const secondary =
    session.username && session.username !== display
      ? session.username
      : undefined

  return (
    <Menu.Root>
      <Menu.Trigger
        aria-label={t('account.open', { name: display })}
        className="flex min-h-10 max-w-[min(20rem,36vw)] items-center gap-2 rounded-md border border-border bg-card py-1 pr-2.5 pl-1.5 text-foreground max-[47.999rem]:max-w-12 max-[47.999rem]:pr-1.5"
      >
        <span
          className="grid size-7 shrink-0 place-items-center rounded-full bg-accent text-xs font-semibold text-accent-foreground"
          aria-hidden="true"
        >
          {display ? initials(display) : <CircleUserRound size={18} />}
        </span>
        <span className="overflow-hidden text-ellipsis whitespace-nowrap max-[47.999rem]:hidden">
          {display}
        </span>
        <ChevronDown size={15} aria-hidden="true" />
      </Menu.Trigger>
      <Menu.Portal>
        <Menu.Positioner className="z-[70]" sideOffset={8} align="end">
          <Menu.Popup className="w-[min(19rem,calc(100vw-2rem))] rounded-lg border border-border bg-popover p-1.5 text-popover-foreground shadow-[0_10px_28px_rgb(24_34_31_/_12%)] outline-none">
            <div className="grid gap-1 p-3 [&_span]:text-xs [&_span]:[overflow-wrap:anywhere] [&_span]:text-muted-foreground [&_strong]:text-sm [&_strong]:font-semibold [&_strong]:[overflow-wrap:anywhere]">
              <strong className="[overflow-wrap:anywhere]">{display}</strong>
              {secondary ? (
                <span className="[overflow-wrap:anywhere]">{secondary}</span>
              ) : null}
            </div>
            <Menu.Separator className="my-1 h-px bg-border" />
            <Menu.Item
              disabled={session.logoutPending}
              className={cn(
                'flex min-h-10 w-full items-center gap-2.5 rounded-md border-0 bg-transparent px-3 text-left text-foreground data-[disabled]:cursor-not-allowed data-[disabled]:opacity-55 data-[highlighted]:bg-secondary data-[highlighted]:text-secondary-foreground',
              )}
              onClick={() => void session.logout()}
            >
              <LogOut size={16} aria-hidden="true" />
              {t(
                session.logoutPending ? 'session.loggingOut' : 'session.logout',
              )}
            </Menu.Item>
          </Menu.Popup>
        </Menu.Positioner>
      </Menu.Portal>
    </Menu.Root>
  )
}

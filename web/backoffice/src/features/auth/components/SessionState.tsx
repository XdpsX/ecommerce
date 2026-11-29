import { useSession } from '../session'
import { Alert, AlertTitle } from '@/shared/components/ui/alert'
import { Button } from '@/shared/components/ui/button'
import { cn } from '@/shared/utils'
import { useTranslation } from 'react-i18next'

export function SessionState({ compact = false }: { compact?: boolean }) {
  const { status, retry } = useSession()
  const { t } = useTranslation('auth')

  return (
    <section
      className={cn(
        compact
          ? 'mb-4 flex items-center gap-3.5 [&_[data-slot=alert-title]]:m-0 [&_[role=alert]]:min-w-0'
          : 'mx-auto flex min-h-[25rem] w-[min(100%,29.375rem)] flex-col items-start justify-center rounded-2xl border border-border bg-card p-10 max-[47.999rem]:min-h-[23.75rem] max-[47.999rem]:px-6 max-[47.999rem]:py-[1.875rem]',
      )}
    >
      {status === 'unavailable' && (
        <>
          <Alert
            aria-labelledby="session-unavailable-title"
            variant="destructive"
            className={compact ? 'mb-0 flex-1' : 'mb-5'}
          >
            <AlertTitle>
              {compact ? (
                <span id="session-unavailable-title">
                  {t('session.unavailable')}
                </span>
              ) : (
                <h1
                  id="session-unavailable-title"
                  className="m-0 text-3xl leading-tight font-medium tracking-[-0.03em]"
                >
                  {t('session.unavailable')}
                </h1>
              )}
            </AlertTitle>
          </Alert>
          <Button type="button" onClick={retry}>
            {t('session.retry')}
          </Button>
        </>
      )}
      {status !== 'unavailable' && (
        <div
          aria-busy="true"
          aria-label={t('session.loading')}
          className="grid w-[min(100%,32rem)] gap-3.5 pt-2"
          role="status"
        >
          <span className="h-11 rounded-md bg-muted" />
          <span className="h-11 w-[88%] rounded-md bg-muted" />
          <span className="h-11 w-[72%] rounded-md bg-muted" />
        </div>
      )}
    </section>
  )
}

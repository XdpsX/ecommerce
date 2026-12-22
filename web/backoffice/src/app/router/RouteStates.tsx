import { Button, buttonVariants } from '@/shared/components/ui/button'
import { Link, useRouter } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'

export function RouteError() {
  const router = useRouter()
  const { t } = useTranslation('common')

  return (
    <section
      className="mx-auto flex min-h-[25rem] w-[min(100%,29.375rem)] flex-col items-start justify-center rounded-2xl border border-border bg-card p-10 max-[47.999rem]:min-h-[23.75rem] max-[47.999rem]:px-6 max-[47.999rem]:py-[1.875rem]"
      aria-labelledby="route-error-title"
    >
      <h1
        id="route-error-title"
        className="mb-3.5 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em]"
      >
        {t('routeError.title')}
      </h1>
      <p className="mb-6 max-w-[26.25rem] text-sm leading-[1.7] text-muted-foreground">
        {t('routeError.description')}
      </p>
      <Button onClick={() => void router.invalidate()} type="button">
        {t('routeError.retry')}
      </Button>
    </section>
  )
}

export function NotFound() {
  const { t } = useTranslation('common')

  return (
    <section
      className="mx-auto flex min-h-[25rem] w-[min(100%,29.375rem)] flex-col items-start justify-center rounded-2xl border border-border bg-card p-10 max-[47.999rem]:min-h-[23.75rem] max-[47.999rem]:px-6 max-[47.999rem]:py-[1.875rem]"
      aria-labelledby="not-found-title"
    >
      <h1
        id="not-found-title"
        className="mb-3.5 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em]"
      >
        <span className="mr-[0.4em] align-[0.08em] text-[0.72em] text-primary tabular-nums">
          404
        </span>
        {t('notFound.title')}
      </h1>
      <p className="mb-6 max-w-[26.25rem] text-sm leading-[1.7] text-muted-foreground">
        {t('notFound.description')}
      </p>
      <Link className={buttonVariants()} to="/">
        {t('notFound.back')}
      </Link>
    </section>
  )
}

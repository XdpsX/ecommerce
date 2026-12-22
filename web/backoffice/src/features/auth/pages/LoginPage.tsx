import { authorizationUrl, beginAuthorization } from '../authorization'
import { Alert, AlertDescription } from '@/shared/components/ui/alert'
import { buttonVariants } from '@/shared/components/ui/button'
import { getSafeReturnPath } from '@/shared/lib/returnPath'
import { useSearch } from '@tanstack/react-router'
import { LockKeyhole } from 'lucide-react'
import { useTheme } from 'next-themes'
import { useTranslation } from 'react-i18next'

export function LoginPage() {
  const { t, i18n } = useTranslation('auth')
  const { returnTo, error, logout, retry } = useSearch({ from: '/login' })
  const { theme } = useTheme()
  const locale = i18n.resolvedLanguage?.toLowerCase().startsWith('vi')
    ? 'vi'
    : 'en'
  const safeReturnTo = getSafeReturnPath(returnTo)
  const signInUrl = authorizationUrl(
    safeReturnTo,
    locale,
    theme === 'dark' ? 'dark' : 'light',
  )

  return (
    <section
      className="mx-auto flex min-h-[25rem] w-[min(100%,29.375rem)] flex-col items-start justify-center rounded-2xl border border-border bg-card p-10 max-[47.999rem]:min-h-[23.75rem] max-[47.999rem]:px-6 max-[47.999rem]:py-[1.875rem]"
      aria-labelledby="login-title"
    >
      <div className="mb-6 grid size-12 place-items-center rounded-lg bg-accent text-primary">
        <LockKeyhole aria-hidden="true" size={22} />
      </div>
      <h1
        id="login-title"
        className="mb-3.5 text-[1.875rem] leading-[1.2] font-medium tracking-[-0.03em]"
      >
        {t('login.title')}
      </h1>
      <p className="mb-6 max-w-[26.25rem] text-sm leading-[1.7] text-muted-foreground">
        {t('login.description')}
      </p>
      {error === 'authentication' && (
        <Alert variant="destructive" className="mb-5">
          <AlertDescription>{t('login.failed')}</AlertDescription>
        </Alert>
      )}
      {error === 'expired' && (
        <Alert variant="destructive" className="mb-5">
          <AlertDescription>{t('login.expired')}</AlertDescription>
        </Alert>
      )}
      {retry && !error && (
        <Alert className="mb-5">
          <AlertDescription>{t('login.interrupted')}</AlertDescription>
        </Alert>
      )}
      {logout === 'unconfirmed' && (
        <Alert variant="destructive" className="mb-5">
          <AlertDescription>{t('login.logoutUnconfirmed')}</AlertDescription>
        </Alert>
      )}
      {logout === 'complete' && (
        <Alert className="mb-5">
          <AlertDescription>{t('login.logoutComplete')}</AlertDescription>
        </Alert>
      )}
      <a
        aria-label={t('login.action')}
        className={buttonVariants()}
        href={signInUrl}
        onClick={(event) => {
          if (
            event.button !== 0 ||
            event.metaKey ||
            event.ctrlKey ||
            event.shiftKey ||
            event.altKey
          )
            return
          event.preventDefault()
          beginAuthorization(signInUrl, true)
        }}
      >
        {t('login.action')}
      </a>
      <p className="mt-5 self-center text-xs font-semibold text-secondary-foreground">
        {t('login.sso')}
      </p>
    </section>
  )
}

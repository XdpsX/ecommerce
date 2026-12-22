import { useTranslation } from 'react-i18next'

export function HomePage() {
  const { t } = useTranslation('home')

  return (
    <section className="grid gap-6" aria-labelledby="dashboard-title">
      <h1
        id="dashboard-title"
        className="mb-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]"
      >
        {t('dashboard.title')}
      </h1>
      <div className="rounded-xl border border-border bg-card px-8 py-7">
        <h2 className="mb-2 text-[1.3125rem] leading-normal font-[650] tracking-[-0.02em]">
          {t('dashboard.greeting')}
        </h2>
        <p className="m-0 text-sm leading-[1.65] text-muted-foreground">
          {t('dashboard.description')}
        </p>
      </div>
    </section>
  )
}

import { useTranslation } from 'react-i18next'

export function HomePage() {
  const { t } = useTranslation('home')

  return (
    <section className="grid gap-6" aria-labelledby="dashboard-title">
      <h1
        id="dashboard-title"
        className="mb-0 text-[2rem] font-medium tracking-[-0.03em]"
      >
        {t('dashboard.title')}
      </h1>
      <div className="rounded-xl border border-border bg-card px-8 py-7">
        <h2 className="mb-2 text-lg font-semibold tracking-[-0.02em]">
          {t('dashboard.greeting')}
        </h2>
        <p className="m-0 text-sm leading-[1.65] text-muted-foreground">
          {t('dashboard.description')}
        </p>
      </div>
    </section>
  )
}

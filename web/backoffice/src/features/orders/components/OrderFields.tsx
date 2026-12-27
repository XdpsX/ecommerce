import { ApiError } from '@/shared/api/client'
import type { OrderSummary } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function PlacedAt({ order }: { order: OrderSummary }) {
  const { t, i18n } = useTranslation('orders')
  const date = new Date(order.createdAt)
  const waiting = order.status === 'PLACED' || order.status === 'CONFIRMED'
  const [now] = useState(() => Date.now())
  const minutes = Math.max(0, Math.floor((now - date.getTime()) / 60000))

  return (
    <div>
      <time dateTime={order.createdAt}>
        {date.toLocaleString(i18n.language)}
      </time>
      {waiting && (
        <p className="text-sm text-muted-foreground">
          {t('waiting', {
            days: Math.floor(minutes / 1440),
            hours: Math.floor(minutes / 60) % 24,
            minutes: minutes % 60,
          })}
        </p>
      )}
    </div>
  )
}

export function OrderError({
  error,
  retry,
}: {
  error: unknown
  retry: () => void
}) {
  const { t } = useTranslation('orders')

  return (
    <div role="alert">
      {t(
        error instanceof ApiError && error.status === 404 ? 'missing' : 'error',
      )}{' '}
      <Button variant="outline" onClick={retry}>
        {t('retry')}
      </Button>
    </div>
  )
}

export function ReturnDisposition({ order }: { order: OrderSummary }) {
  const { t } = useTranslation('orders')
  const disposition = order.afterSales
  if (!disposition) return null
  if (disposition.state === 'CLOSED') {
    const refunded =
      disposition.kind === 'CUSTOMER_RETURN' && order.total !== '0'

    return <p>{t(refunded ? 'afterSales.refunded' : 'afterSales.noRefund')}</p>
  }

  return <p>{t('afterSales.' + disposition.state)}</p>
}

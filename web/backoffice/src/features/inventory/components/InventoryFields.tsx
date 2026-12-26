import { ApiError } from '@/shared/api/client'
import type { InventoryItem } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { Link } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'

export function InventoryProduct({
  item,
  shopId,
  productRead,
}: {
  item: InventoryItem
  shopId: string
  productRead: boolean
}) {
  return productRead ? (
    <Link
      className="text-primary underline underline-offset-2"
      to="/shops/$shopId/products/$productId"
      params={{ shopId, productId: item.productId }}
      search={{ page: 0, size: 20, sortBy: 'createdAt', sortDirection: 'desc' }}
    >
      {item.productName}
    </Link>
  ) : (
    item.productName
  )
}

export function InventoryAudit({ item }: { item: InventoryItem }) {
  const { t, i18n } = useTranslation('inventory')

  return (
    <div className="grid gap-1">
      {item.version === 0 ? (
        <span>{t('opening')}</span>
      ) : (
        <>
          {item.updatedAt && (
            <time dateTime={item.updatedAt}>
              {new Date(item.updatedAt).toLocaleString(i18n.language)}
            </time>
          )}
          <span className="text-xs [overflow-wrap:anywhere] text-muted-foreground">
            {item.updatedBy}
          </span>
        </>
      )}
      <span className="text-xs text-muted-foreground">
        {t('version')} {item.version}
      </span>
    </div>
  )
}

export function InventoryError({
  error,
  retry,
}: {
  error: unknown
  retry: () => void
}) {
  const { t } = useTranslation('inventory')
  const status = error instanceof ApiError ? error.status : 0

  return (
    <div className="grid justify-items-start gap-3">
      <p role="alert">
        {status === 403
          ? t('shops:workspace.denied')
          : t(status === 404 ? 'notFound' : 'error')}
      </p>
      <Button variant="outline" onClick={retry}>
        {t('retry')}
      </Button>
    </div>
  )
}

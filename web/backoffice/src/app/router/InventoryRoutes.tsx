import { useSession } from '@/features/auth/session'
import { uuid } from '@/features/inventory/model/search'
import { InventoryDetailPage } from '@/features/inventory/pages/InventoryDetailPage'
import {
  InventoryListPage,
  KnownSkuForm,
} from '@/features/inventory/pages/InventoryListPage'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { WorkspaceAccess } from '@/features/shops/components/WorkspaceAccess'
import { getSessionGeneration } from '@/shared/api/client'
import { useParams } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'

export function InventoryRoute() {
  const { shopId, skuId } = useParams({ strict: false })
  const { subject } = useSession()
  const { data } = useWorkspaceCapabilities()
  const { t } = useTranslation('inventory')
  const read = !!data?.inventoryRead
  const key = [getSessionGeneration(), subject, shopId, skuId].join(':')

  return (
    <WorkspaceAccess
      key={key}
      capability={read ? 'inventoryRead' : 'inventoryWrite'}
    >
      {!shopId ||
      !uuid.test(shopId) ||
      (skuId !== undefined && !uuid.test(skuId)) ? (
        <p role="alert">{t('notFound')}</p>
      ) : skuId ? (
        <InventoryDetailPage
          shopId={shopId}
          skuId={skuId}
          read={read}
          write={!!data?.inventoryWrite}
          productRead={!!data?.productRead}
        />
      ) : read ? (
        <InventoryListPage shopId={shopId} productRead={!!data?.productRead} />
      ) : (
        <KnownSkuForm shopId={shopId} />
      )}
    </WorkspaceAccess>
  )
}

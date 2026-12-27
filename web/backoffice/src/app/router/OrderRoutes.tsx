import { useSession } from '@/features/auth/session'
import { OrderDetailPage } from '@/features/orders/pages/OrderDetailPage'
import { OrderListPage } from '@/features/orders/pages/OrderListPage'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { WorkspaceAccess } from '@/features/shops/components/WorkspaceAccess'
import { getSessionGeneration } from '@/shared/api/client'
import { uuid } from '@/shared/lib/uuid'
import { useParams } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'

export function OrderRoute() {
  const { shopId, orderId } = useParams({ strict: false })
  const { subject } = useSession()
  const { data } = useWorkspaceCapabilities()
  const { t } = useTranslation('orders')
  const read = !!data?.orderRead

  return (
    <WorkspaceAccess
      key={[
        getSessionGeneration(),
        subject,
        shopId,
        orderId,
        read,
        data?.orderWrite,
      ].join(':')}
      capability={read ? 'orderRead' : 'orderWrite'}
    >
      {!shopId ||
      !uuid.test(shopId) ||
      (orderId !== undefined && !uuid.test(orderId)) ? (
        <p role="alert">{t('missing')}</p>
      ) : orderId ? (
        <OrderDetailPage
          shopId={shopId}
          orderId={orderId}
          read={read}
          write={!!data?.orderWrite}
          inventoryRead={!!data?.inventoryRead}
        />
      ) : (
        <OrderListPage shopId={shopId} read={read} />
      )}
    </WorkspaceAccess>
  )
}

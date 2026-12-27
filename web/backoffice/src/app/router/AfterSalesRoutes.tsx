import { AfterSalesDetailPage } from '@/features/after-sales/pages/AfterSalesDetailPage'
import { AfterSalesListPage } from '@/features/after-sales/pages/AfterSalesListPage'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { WorkspaceAccess } from '@/features/shops/components/WorkspaceAccess'
import { getSessionGeneration } from '@/shared/api/client'
import { uuid } from '@/shared/lib/uuid'
import { useParams } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'

export function AfterSalesRoute() {
  const { shopId, caseId } = useParams({ strict: false })
  const { subject } = useSession()
  const { data } = useWorkspaceCapabilities()
  const { t } = useTranslation('afterSales')
  const read = !!data?.afterSalesRead
  const write = !!data?.afterSalesWrite
  const scope = {
    shopId: shopId ?? '',
    read,
    write,
    subject,
    generation: getSessionGeneration(),
    orderRead: !!data?.orderRead,
    inventoryRead: !!data?.inventoryRead,
  }

  return (
    <WorkspaceAccess
      key={[scope.generation, subject, shopId, caseId].join(':')}
      capability={read ? 'afterSalesRead' : 'afterSalesWrite'}
    >
      {!shopId ||
      !uuid.test(shopId) ||
      (caseId !== undefined && !uuid.test(caseId)) ? (
        <p role="alert">{t('missing')}</p>
      ) : caseId ? (
        <AfterSalesDetailPage scope={scope} caseId={caseId} />
      ) : (
        <AfterSalesListPage scope={scope} />
      )}
    </WorkspaceAccess>
  )
}

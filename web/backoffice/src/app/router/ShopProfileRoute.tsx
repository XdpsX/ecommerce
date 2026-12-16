import { RequireAuth } from '@/app/guards/RequireAuth'
import { WorkspaceAccess } from '@/features/shops/components/WorkspaceAccess'
import { ShopProfilePage } from '@/features/shops/pages/ShopProfilePage'
import { useParams } from '@tanstack/react-router'

export function ShopProfileRoute() {
  const { shopId } = useParams({ from: '/shops/$shopId/profile' })

  return (
    <RequireAuth>
      <WorkspaceAccess capability="shopRead">
        <ShopProfilePage key={shopId} />
      </WorkspaceAccess>
    </RequireAuth>
  )
}

import { ProductCreatePage } from '@/features/products/pages/ProductCreatePage'
import { ProductDetailPage } from '@/features/products/pages/ProductDetailPage'
import { ProductEditPage } from '@/features/products/pages/ProductEditPage'
import { ProductListPage } from '@/features/products/pages/ProductListPage'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { Button } from '@/shared/components/ui/button'
import { useParams } from '@tanstack/react-router'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'

function ProductEditorAccess({
  capability,
  children,
}: {
  capability: 'create' | 'edit'
  children: ReactNode
}) {
  const capabilities = useWorkspaceCapabilities()
  const [previouslyAllowed, setPreviouslyAllowed] = useState(false)
  const { t } = useTranslation('shops')
  const allowed = capabilities.data
    ? capability === 'create'
      ? capabilities.data.productWrite && capabilities.data.catalogLookupRead
      : capabilities.data.productWrite && capabilities.data.productRead
    : false
  if (allowed && !previouslyAllowed) setPreviouslyAllowed(true)
  if (capabilities.isPending)
    return <p role="status">{t('workspace.loading')}</p>
  if (capabilities.isError && !previouslyAllowed)
    return (
      <section className="grid gap-3">
        <p role="alert">{t('workspace.unavailable')}</p>
        <Button className="w-fit" onClick={() => void capabilities.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (!allowed && !previouslyAllowed)
    return (
      <section className="grid gap-2">
        <h1 className="text-2xl font-semibold">{t('workspace.deniedTitle')}</h1>
        <p role="status">{t('workspace.denied')}</p>
      </section>
    )

  return children
}

export function ProductListRoute() {
  return <ProductListPage />
}

export function ProductDetailRoute() {
  const { shopId, productId } = useParams({
    from: '/shops/$shopId/products/$productId',
  })

  return (
    <ProductDetailAccess>
      <ProductDetailPage key={`${shopId}:${productId}`} />
    </ProductDetailAccess>
  )
}

function ProductDetailAccess({ children }: { children: ReactNode }) {
  const capabilities = useWorkspaceCapabilities()
  const { t } = useTranslation('shops')
  if (capabilities.isPending)
    return <p role="status">{t('workspace.loading')}</p>
  if (capabilities.isError)
    return (
      <section className="grid gap-3">
        <p role="alert">{t('workspace.unavailable')}</p>
        <Button className="w-fit" onClick={() => void capabilities.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (!capabilities.data.productRead && !capabilities.data.productWrite)
    return (
      <section className="grid gap-2">
        <h1 className="text-2xl font-semibold">{t('workspace.deniedTitle')}</h1>
        <p role="status">{t('workspace.denied')}</p>
      </section>
    )

  return children
}

export function ProductCreateRoute() {
  return (
    <ProductEditorAccess capability="create">
      <ProductCreatePage />
    </ProductEditorAccess>
  )
}

export function ProductEditRoute() {
  const { shopId, productId } = useParams({
    from: '/shops/$shopId/products/$productId/edit',
  })

  return (
    <ProductEditorAccess capability="edit">
      <ProductEditPage key={`${shopId}:${productId}`} />
    </ProductEditorAccess>
  )
}

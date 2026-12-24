import { ProductForm } from '../components/ProductForm'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { getSessionGeneration } from '@/shared/api/client'
import { Link, useNavigate, useParams, useSearch } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductCreatePage() {
  const { shopId } = useParams({ from: '/shops/$shopId/products/new' })
  const search = useSearch({ from: '/shops/$shopId/products/new' })
  const { subject } = useSession()
  const [entry] = useState(() => crypto.randomUUID())
  const { t } = useTranslation('products')
  const navigate = useNavigate()
  const capabilities = useWorkspaceCapabilities()

  return (
    <div className="grid min-w-0 gap-4">
      <Link to="/shops/$shopId/products" params={{ shopId }} search={search}>
        {t('editor.backToProducts')}
      </Link>
      <ProductForm
        key={`${subject}:${getSessionGeneration()}:${shopId}:${entry}`}
        shopId={shopId}
        listSearch={search}
        onComplete={(created, wasCreated) => {
          if (wasCreated && capabilities.data?.productRead)
            void navigate({
              to: '/shops/$shopId/products/$productId',
              params: { shopId, productId: created.id },
              search,
            })
        }}
      />
    </div>
  )
}

import { productDetailOptions } from '../api/products'
import { ProductForm } from '../components/ProductForm'
import { useSession } from '@/features/auth/session'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import { Button } from '@/shared/components/ui/button'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useParams, useSearch } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductEditPage() {
  const { shopId, productId } = useParams({
    from: '/shops/$shopId/products/$productId/edit',
  })
  const search = useSearch({ from: '/shops/$shopId/products/$productId/edit' })
  const { subject } = useSession()
  const { t } = useTranslation('products')
  const navigate = useNavigate()
  const [entry] = useState(() => crypto.randomUUID())
  const query = useQuery(
    productDetailOptions(
      getSessionGeneration(),
      subject,
      shopId,
      productId,
      entry,
    ),
  )
  const status = query.error instanceof ApiError ? query.error.status : 0

  if (query.isPending) return <p role="status">{t('editor.loading')}</p>
  if (query.isError)
    return (
      <section className="grid justify-items-start gap-3">
        <h1 className="m-0 text-2xl font-semibold">
          {status === 404
            ? t('errors.notFoundTitle')
            : status === 403
              ? t('errors.readForbiddenTitle')
              : t('errors.loadFailed')}
        </h1>
        <p role="alert">
          {status === 404
            ? t('errors.notFound')
            : status === 403
              ? t('errors.readForbidden')
              : t('errors.loadFailed')}
        </p>
        {status !== 404 && (
          <Button variant="outline" onClick={() => void query.refetch()}>
            {t('actions.retry')}
          </Button>
        )}
        <Link to="/shops/$shopId/products" params={{ shopId }} search={search}>
          {t('editor.backToProducts')}
        </Link>
      </section>
    )

  return (
    <ProductForm
      key={`${subject}:${getSessionGeneration()}:${shopId}:${productId}:${entry}`}
      shopId={shopId}
      listSearch={search}
      product={query.data}
      onComplete={() =>
        void navigate({
          to: '/shops/$shopId/products/$productId',
          params: { shopId, productId },
          search,
        })
      }
    />
  )
}

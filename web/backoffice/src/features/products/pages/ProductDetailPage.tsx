import { productDetailOptions } from '../api/products'
import { ProductGallery } from '../components/ProductGallery'
import { ProductPublicationActions } from '../components/ProductPublicationActions'
import { ProductVariants } from '../components/ProductVariants'
import { formatVnd } from '../model/skuPrice'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import { Button } from '@/shared/components/ui/button'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams, useSearch } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductDetailPage() {
  const { shopId, productId } = useParams({
    from: '/shops/$shopId/products/$productId',
  })
  const { subject, displayName } = useSession()
  const capabilities = useWorkspaceCapabilities()
  const search = useSearch({ from: '/shops/$shopId/products/$productId' })
  const { t, i18n } = useTranslation('products')
  const [entry] = useState(() => crypto.randomUUID())
  const query = useQuery({
    ...productDetailOptions(
      getSessionGeneration(),
      subject,
      shopId,
      productId,
      entry,
    ),
    enabled: Boolean(capabilities.data?.productRead && subject),
  })
  const status = query.error instanceof ApiError ? query.error.status : 0

  if (capabilities.isPending) return <p role="status">{t('detail.loading')}</p>
  if (!capabilities.data?.productRead && capabilities.data?.productWrite)
    return (
      <section
        className="grid min-w-0 gap-6"
        aria-labelledby="product-detail-title"
      >
        <header className="grid gap-1.5">
          <p className="text-sm text-muted-foreground">
            {t('list.shopWorkspace')} / {t('list.title')}
          </p>
          <h1 id="product-detail-title" className="m-0 text-2xl font-semibold">
            {t('sku.writeOnlyTitle')}
          </h1>
          <p className="m-0 text-sm text-muted-foreground">
            {t('sku.writeOnly')}
          </p>
        </header>
        <ProductPublicationActions
          key={`publication:${getSessionGeneration()}:${subject}:${shopId}:${productId}`}
          shopId={shopId}
          productId={productId}
        />
        <ProductVariants
          key={`${getSessionGeneration()}:${subject}:${shopId}:${productId}`}
          shopId={shopId}
          productId={productId}
          initialVersion={0}
        />
      </section>
    )

  if (query.isPending) return <p role="status">{t('detail.loading')}</p>
  if (query.isError)
    return (
      <section
        className="grid justify-items-start gap-3"
        aria-labelledby="product-error-title"
      >
        <h1 id="product-error-title" className="m-0 text-2xl font-semibold">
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
          {t('detail.backToProducts')}
        </Link>
      </section>
    )

  const product = query.data

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="product-detail-title"
    >
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          <Link to="/shops/$shopId/profile" params={{ shopId }}>
            {t('list.shopWorkspace')}
          </Link>
          <span aria-hidden="true"> / </span>
          <Link
            to="/shops/$shopId/products"
            params={{ shopId }}
            search={search}
          >
            {t('list.title')}
          </Link>
        </p>
        <h1
          id="product-detail-title"
          className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight break-words max-[47.5rem]:text-[1.5625rem]"
        >
          {product.name}
        </h1>
        <ProductPublicationActions
          key={`publication:${getSessionGeneration()}:${subject}:${shopId}:${productId}`}
          shopId={shopId}
          productId={productId}
          initial={{
            productId,
            version: product.version,
            publicationStatus: product.publicationStatus,
            effectivelyVisible: product.effectivelyVisible ?? false,
            publicationBlockers: product.publicationBlockers ?? [],
          }}
        />
        <p className="m-0 text-sm text-muted-foreground">
          {t('fields.priceRange')}:{' '}
          {product.priceRange
            ? `${formatVnd(product.priceRange.min, i18n.language)} – ${formatVnd(product.priceRange.max, i18n.language)}`
            : t('sku.unpriced')}
        </p>
        {capabilities.data?.productWrite && (
          <Link
            className="mt-2 inline-flex min-h-10 w-fit items-center rounded-md border border-border px-3.5 text-sm font-medium hover:bg-hover"
            to="/shops/$shopId/products/$productId/edit"
            params={{ shopId, productId }}
            search={search}
          >
            {t('editor.editAction')}
          </Link>
        )}
      </header>

      <dl className="grid min-w-0 gap-x-8 gap-y-5 border-y border-border py-5 sm:grid-cols-2">
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.slug')}
          </dt>
          <dd className="m-0 text-sm break-all">{product.slug}</dd>
        </div>
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.category')}
          </dt>
          <dd className="m-0 text-sm break-words">
            {product.category.breadcrumb.join(' / ')}
            {!product.category.assignable && (
              <span className="mt-1 block text-xs text-muted-foreground">
                {t('detail.retainedInactive')}
              </span>
            )}
          </dd>
        </div>
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.brand')}
          </dt>
          <dd className="m-0 text-sm break-words">
            {product.brand?.name ?? t('values.none')}
            {product.brand && !product.brand.assignable && (
              <span className="mt-1 block text-xs text-muted-foreground">
                {t('detail.retainedInactive')}
              </span>
            )}
          </dd>
        </div>
        <div className="grid min-w-0 gap-1.5 sm:col-span-2">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.description')}
          </dt>
          <dd className="m-0 text-sm break-words whitespace-pre-wrap">
            {product.description || t('values.none')}
          </dd>
        </div>
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.createdAt')}
          </dt>
          <dd className="m-0 text-sm">
            {new Date(product.createdAt).toLocaleString(i18n.language)}
            <span className="mt-1 block text-xs text-muted-foreground">
              {product.createdBy === subject && displayName
                ? displayName
                : product.createdBy}
            </span>
          </dd>
        </div>
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.updatedAt')}
          </dt>
          <dd className="m-0 text-sm">
            {new Date(product.updatedAt).toLocaleString(i18n.language)}
            <span className="mt-1 block text-xs text-muted-foreground">
              {product.updatedBy === subject && displayName
                ? displayName
                : product.updatedBy}
            </span>
          </dd>
        </div>
        <div className="grid min-w-0 gap-1.5">
          <dt className="text-xs font-medium text-muted-foreground">
            {t('fields.version')}
          </dt>
          <dd className="m-0 text-sm tabular-nums">{product.version}</dd>
        </div>
      </dl>
      <ProductGallery
        key={`gallery:${getSessionGeneration()}:${subject}:${shopId}:${productId}`}
        shopId={shopId}
        productId={productId}
      />
      {capabilities.data?.productRead && (
        <ProductVariants
          key={`${getSessionGeneration()}:${subject}:${shopId}:${productId}`}
          shopId={shopId}
          productId={productId}
          initialVersion={product.version}
        />
      )}
    </section>
  )
}

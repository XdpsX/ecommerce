import { productListOptions } from '../api/products'
import { CatalogFilterField } from '../components/CatalogFilterField'
import {
  normalizeProductText,
  productListParams,
  type ProductSearch,
} from '../model/productSearch'
import { formatVnd } from '../model/skuPrice'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import type { ProductSummary } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useParams, useSearch } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Filters = {
  q: string
  slug: string
  categoryId?: string | undefined
  brandId?: string | undefined
}

function filtersFrom(search: ProductSearch): Filters {
  return {
    q: search.q ?? '',
    slug: search.slug ?? '',
    categoryId: search.categoryId,
    brandId: search.brandId,
  }
}

export function ProductListPage() {
  const { shopId } = useParams({ from: '/shops/$shopId/products' })
  const search = useSearch({ from: '/shops/$shopId/products' })
  const navigate = useNavigate({ from: '/shops/$shopId/products' })
  const { subject, displayName } = useSession()
  const capabilities = useWorkspaceCapabilities()
  const { t, i18n } = useTranslation('products')
  const searchKey = JSON.stringify(search)
  const [filterDraft, setFilterDraft] = useState(() => ({
    key: searchKey,
    value: filtersFrom(search),
  }))
  const filters =
    filterDraft.key === searchKey ? filterDraft.value : filtersFrom(search)
  const query = useQuery(
    productListOptions(
      getSessionGeneration(),
      subject,
      shopId,
      productListParams(search),
    ),
  )

  useEffect(() => {
    if (!query.data) return
    const last = Math.max(0, query.data.totalPages - 1)
    if (search.page > last)
      void navigate({
        search: (previous) => ({ ...previous, page: last }),
        replace: true,
      })
  }, [navigate, query.data, search.page])

  function updateFilters(update: (current: Filters) => Filters) {
    setFilterDraft({ key: searchKey, value: update(filters) })
  }

  function apply() {
    void navigate({
      search: (previous) => {
        const next = { ...previous, page: 0 }
        delete next.q
        delete next.slug
        delete next.categoryId
        delete next.brandId
        const q = normalizeProductText(filters.q)
        const slug = normalizeProductText(filters.slug)

        return {
          ...next,
          ...(q ? { q } : {}),
          ...(slug ? { slug } : {}),
          ...(filters.categoryId ? { categoryId: filters.categoryId } : {}),
          ...(filters.brandId ? { brandId: filters.brandId } : {}),
        }
      },
    })
  }

  function clear() {
    updateFilters(() => ({
      q: '',
      slug: '',
      categoryId: undefined,
      brandId: undefined,
    }))
    void navigate({
      search: (previous) => {
        const next = { ...previous, page: 0 }
        delete next.q
        delete next.slug
        delete next.categoryId
        delete next.brandId

        return next
      },
    })
  }

  const categoryLabels = new Map(
    (query.data?.content ?? []).map((product) => [
      product.category.id,
      product.category.breadcrumb.join(' / '),
    ]),
  )
  const brandLabels = new Map(
    (query.data?.content ?? [])
      .filter((product) => product.brand)
      .map((product) => [product.brand!.id, product.brand!.name]),
  )
  const columns: DataTableColumn<ProductSummary>[] = [
    {
      id: 'name',
      header: t('fields.product'),
      rowHeader: true,
      sortable: true,
      cell: (product) => (
        <div className="grid gap-1">
          <Link
            className="font-medium text-primary underline-offset-4 hover:underline"
            to="/shops/$shopId/products/$productId"
            params={{ shopId, productId: product.id }}
            search={search}
          >
            {product.name}
          </Link>
          <span className="text-xs text-muted-foreground">/{product.slug}</span>
        </div>
      ),
    },
    {
      id: 'category',
      header: t('fields.category'),
      cell: (product) => product.category.breadcrumb.join(' / '),
    },
    {
      id: 'brand',
      header: t('fields.brand'),
      cell: (product) => product.brand?.name ?? t('values.none'),
    },
    {
      id: 'publicationStatus',
      header: t('fields.status'),
      cell: (product) => (
        <div className="grid justify-items-start gap-1">
          <span className="inline-flex rounded-sm bg-muted px-2 py-1 text-xs font-medium">
            {t(`publication.states.${product.publicationStatus}`)}
          </span>
          <span className="text-xs text-muted-foreground">
            {t(
              product.effectivelyVisible
                ? 'publication.visible'
                : 'publication.hidden',
            )}
          </span>
        </div>
      ),
    },
    {
      id: 'priceRange',
      header: t('fields.priceRange'),
      cell: (product) =>
        product.priceRange
          ? `${formatVnd(product.priceRange.min, i18n.language)} – ${formatVnd(product.priceRange.max, i18n.language)}`
          : t('sku.unpriced'),
    },
    {
      id: 'updatedAt',
      header: t('fields.updatedAt'),
      sortable: true,
      sortDescFirst: false,
      cell: (product) => (
        <div className="grid gap-1 text-xs">
          <span className="text-muted-foreground">
            {product.updatedBy === subject && displayName
              ? displayName
              : product.updatedBy}
          </span>
          <time dateTime={product.updatedAt}>
            {new Date(product.updatedAt).toLocaleString(i18n.language)}
          </time>
        </div>
      ),
    },
  ]

  const hasFilters = Boolean(
    search.q || search.slug || search.categoryId || search.brandId,
  )
  const status = query.error instanceof ApiError ? query.error.status : 0

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="product-list-title"
    >
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          <Link to="/shops/$shopId/profile" params={{ shopId }}>
            {t('list.shopWorkspace')}
          </Link>
          <span aria-hidden="true"> / </span>
          {t('list.title')}
        </p>
        <h1
          id="product-list-title"
          className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]"
        >
          {t('list.title')}
        </h1>
        <p className="m-0 text-sm text-muted-foreground">
          {t('list.description')}
        </p>
        {capabilities.data?.productWrite &&
          capabilities.data.catalogLookupRead && (
            <Link
              className="mt-2 inline-flex min-h-10 w-fit items-center rounded-md bg-primary px-3.5 text-sm font-medium text-primary-foreground hover:bg-primary-hover"
              to="/shops/$shopId/products/new"
              params={{ shopId }}
              search={search}
            >
              {t('editor.createAction')}
            </Link>
          )}
      </header>
      <section
        className="grid gap-3 border-y border-border py-4"
        aria-label={t('list.filters')}
      >
        <div className="grid grid-cols-[minmax(12rem,1fr)_repeat(2,minmax(9rem,0.65fr))] items-end gap-3 max-[68.75rem]:grid-cols-2 max-[32rem]:grid-cols-1">
          <label className="grid gap-1.5 text-[0.8125rem] font-medium max-[68.75rem]:col-span-2 max-[32rem]:col-span-1">
            {t('list.search')}
            <SearchInput
              value={filters.q}
              placeholder={t('list.searchPlaceholder')}
              onChange={(event) =>
                updateFilters((current) => ({
                  ...current,
                  q: event.currentTarget.value,
                }))
              }
              onKeyDown={(event) => {
                if (event.key === 'Enter') apply()
              }}
            />
          </label>
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
            {t('list.exactSlug')}
            <SearchInput
              value={filters.slug}
              maxLength={200}
              placeholder={t('list.slugPlaceholder')}
              onChange={(event) =>
                updateFilters((current) => ({
                  ...current,
                  slug: event.currentTarget.value,
                }))
              }
            />
          </label>
          <CatalogFilterField
            kind="category"
            label={t('fields.category')}
            value={filters.categoryId}
            selectedLabel={categoryLabels.get(filters.categoryId ?? '')}
            canLookup={capabilities.data?.catalogLookupRead ?? false}
            onChange={(categoryId) =>
              updateFilters((current) => ({ ...current, categoryId }))
            }
          />
          <CatalogFilterField
            kind="brand"
            label={t('fields.brand')}
            value={filters.brandId}
            selectedLabel={brandLabels.get(filters.brandId ?? '')}
            canLookup={capabilities.data?.catalogLookupRead ?? false}
            onChange={(brandId) =>
              updateFilters((current) => ({ ...current, brandId }))
            }
          />
          <div className="flex flex-wrap gap-2 max-[68.75rem]:col-span-2 max-[32rem]:col-span-1">
            <Button onClick={apply}>{t('list.apply')}</Button>
            <Button variant="outline" disabled={!hasFilters} onClick={clear}>
              {t('list.clear')}
            </Button>
          </div>
        </div>
      </section>

      {query.isPending ? (
        <p role="status">{t('list.loading')}</p>
      ) : query.isError ? (
        <div className="grid justify-items-start gap-3 border-y border-border py-8">
          <h2 className="m-0 text-xl font-semibold">
            {status === 403
              ? t('errors.readForbiddenTitle')
              : t('errors.loadFailed')}
          </h2>
          <p role="alert">
            {status === 403
              ? t('errors.readForbidden')
              : t('errors.loadFailed')}
          </p>
          <Button variant="outline" onClick={() => void query.refetch()}>
            {t('actions.retry')}
          </Button>
        </div>
      ) : query.data.content.length === 0 ? (
        <div className="grid gap-2 border-y border-border py-8">
          <h2 className="m-0 text-xl font-semibold">
            {hasFilters ? t('list.noResultsTitle') : t('list.emptyTitle')}
          </h2>
          <p className="m-0 text-sm text-muted-foreground">
            {hasFilters ? t('list.noResults') : t('list.empty')}
          </p>
        </div>
      ) : (
        <DataTable
          data={query.data.content}
          columns={columns}
          caption={t('list.tableCaption')}
          busy={query.isFetching}
          sorting={{
            id: search.sortBy,
            desc: search.sortDirection === 'desc',
          }}
          onSortChange={(id, direction) => {
            if (id !== 'name' && id !== 'updatedAt') return
            void navigate({
              search: (previous) => ({
                ...previous,
                sortBy: id,
                sortDirection: direction,
                page: 0,
              }),
            })
          }}
          pagination={{
            pageIndex: search.page,
            pageSize: search.size,
            pageCount: query.data.totalPages,
            onPageChange: (page) =>
              void navigate({ search: (previous) => ({ ...previous, page }) }),
            label: t('list.pagination'),
            summary: t('list.pageSummary', {
              page: search.page + 1,
              pages: query.data.totalPages,
              total: query.data.totalElements,
            }),
            previousLabel: t('actions.previous'),
            nextLabel: t('actions.next'),
          }}
        />
      )}
    </section>
  )
}

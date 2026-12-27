import { inventoryQueries } from '../api/inventory'
import {
  InventoryAudit,
  InventoryError,
  InventoryProduct,
} from '../components/InventoryFields'
import { useInventoryPagination } from '../components/useInventoryPagination'
import {
  validateInventoryDetailSearch,
  validateInventorySearch,
} from '../model/search'
import { useSession } from '@/features/auth/session'
import { getSessionGeneration } from '@/shared/api/client'
import type { InventoryItem } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import {
  codePointLength,
  trimAndNormalizeNfc,
  validDatabaseText,
} from '@/shared/lib/unicode'
import { uuidPattern } from '@/shared/lib/uuid'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useSearch } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

function InventoryHeader({ read }: { read: boolean }) {
  const { t } = useTranslation('inventory')

  return (
    <header className="grid gap-1.5">
      <p className="text-sm text-muted-foreground">
        {t('shop')} / {t('title')}
      </p>
      <h1 className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]">
        {t('title')}
      </h1>
      <p className="text-sm text-muted-foreground">
        {t(read ? 'description' : 'known')}
      </p>
    </header>
  )
}

export function KnownSkuForm({ shopId }: { shopId: string }) {
  const { t } = useTranslation('inventory')
  const navigate = useNavigate()

  return (
    <section className="grid min-w-0 gap-6">
      <InventoryHeader read={false} />
      <form
        className="grid max-w-md min-w-0 justify-items-start gap-3"
        onSubmit={(event) => {
          event.preventDefault()
          const skuId = new FormData(event.currentTarget).get('skuId')
          if (typeof skuId !== 'string') return
          void navigate({
            to: '/shops/$shopId/inventory/$skuId',
            params: { shopId, skuId },
            search: validateInventoryDetailSearch({}),
          })
        }}
      >
        <label className="grid w-full gap-1.5 text-sm font-medium">
          {t('skuId')}
          <SearchInput name="skuId" pattern={uuidPattern} required />
        </label>
        <Button type="submit">{t('adjust')}</Button>
      </form>
    </section>
  )
}

const route = '/shops/$shopId/inventory'
function InventoryFilters() {
  const search = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const { t } = useTranslation('inventory')
  const [q, setQ] = useState(search.q ?? '')
  const [productId, setProductId] = useState(search.productId ?? '')
  const [status, setStatus] = useState<string>(search.skuStatus ?? 'all')
  const [state, setState] = useState<string>(search.stockState ?? 'all')
  const tooLong =
    !validDatabaseText(q) || codePointLength(trimAndNormalizeNfc(q)) > 200
  const defaults = {
    page: 0,
    size: search.size,
    sortBy: search.sortBy,
    sortDirection: search.sortDirection,
  }
  const options = (values: string[]) =>
    values.map((value) => ({ value, label: t(value) }))

  return (
    <form
      aria-label={t('filters')}
      className="grid grid-cols-4 items-end gap-3 border-y border-border py-4 text-[0.8125rem] font-medium max-[68.75rem]:grid-cols-2 max-[32rem]:grid-cols-1"
      onSubmit={(event) => {
        event.preventDefault()
        if (!tooLong)
          void navigate({
            search: validateInventorySearch({
              ...defaults,
              q,
              productId,
              skuStatus: status,
              stockState: state,
            }),
          })
      }}
    >
      <label className="grid gap-1.5">
        {t('q')}
        <SearchInput
          value={q}
          onChange={(e) => setQ(e.currentTarget.value)}
          aria-invalid={tooLong}
        />
        {tooLong && <span role="alert">{t('limit')}</span>}
      </label>
      <label className="grid gap-1.5">
        {t('productId')}
        <SearchInput
          value={productId}
          pattern={uuidPattern}
          onChange={(e) => setProductId(e.currentTarget.value)}
        />
      </label>
      <label className="grid gap-1.5">
        {t('status')}
        <SelectField
          value={status}
          onValueChange={setStatus}
          options={options(['all', 'ACTIVE', 'INACTIVE'])}
        />
      </label>
      <label className="grid gap-1.5">
        {t('state')}
        <SelectField
          value={state}
          onValueChange={setState}
          options={options(['all', 'IN_STOCK', 'OUT_OF_STOCK'])}
        />
      </label>
      <div className="flex flex-wrap gap-2 min-[32.01rem]:col-span-2">
        <Button type="submit">{t('apply')}</Button>
        <Button
          type="button"
          variant="outline"
          onClick={() => {
            setQ('')
            setProductId('')
            setState('all')
            setStatus('all')
            void navigate({ search: defaults })
          }}
        >
          {t('clear')}
        </Button>
      </div>
    </form>
  )
}

export function InventoryListPage({
  shopId,
  productRead,
}: {
  shopId: string
  productRead: boolean
}) {
  const { subject } = useSession()
  const { t, i18n } = useTranslation('inventory')
  const search = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const query = useQuery(
    inventoryQueries(getSessionGeneration(), subject, shopId).list(search),
  )
  const pagination = useInventoryPagination(
    t('title'),
    search.page,
    query.data,
    (page) => void navigate({ search: { ...search, page } }),
    search.size,
  )
  useEffect(() => {
    if (!query.data) return
    const page = Math.max(0, query.data.totalPages - 1)
    if (search.page > page)
      void navigate({ search: { ...search, page }, replace: true })
  }, [query.data, navigate, search])

  const columns: DataTableColumn<InventoryItem>[] = [
    {
      id: 'skuCode',
      header: t('sku'),
      rowHeader: true,
      sortable: true,
      cell: (item) => (
        <Link
          className="text-primary underline underline-offset-2"
          to="/shops/$shopId/inventory/$skuId"
          params={{ shopId, skuId: item.skuId }}
          search={{ ...search, historyPage: 0 }}
        >
          {item.skuCode}
          <span className="sr-only"> {t('detail')}</span>
        </Link>
      ),
    },
    {
      id: 'product',
      header: t('product'),
      cell: (item) => (
        <InventoryProduct
          item={item}
          shopId={shopId}
          productRead={productRead}
        />
      ),
    },
    { id: 'status', header: t('status'), cell: (item) => t(item.skuStatus) },
    {
      id: 'onHand',
      header: t('onHand'),
      sortable: true,
      cell: (item) => (
        <span className="font-semibold tabular-nums">
          {item.onHand.toLocaleString(i18n.language)}
        </span>
      ),
    },
    {
      id: 'reserved',
      header: t('reserved'),
      cell: (item) => item.reserved.toLocaleString(i18n.language),
    },
    {
      id: 'available',
      header: t('available'),
      cell: (item) => item.available.toLocaleString(i18n.language),
    },
    {
      id: 'updatedAt',
      header: t('updated'),
      sortable: true,
      cell: (item) => <InventoryAudit item={item} />,
    },
  ]

  return (
    <section className="grid min-w-0 gap-6">
      <InventoryHeader read />
      <InventoryFilters key={JSON.stringify(search)} />
      {query.isPending ? (
        <p role="status">{t('loading')}</p>
      ) : query.isError ? (
        <InventoryError
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : !query.data.content.length ? (
        <p role="status">
          {t(
            search.q ||
              search.productId ||
              search.skuStatus ||
              search.stockState
              ? 'noResults'
              : 'empty',
          )}
        </p>
      ) : (
        <DataTable
          data={query.data.content.map((item) => ({ ...item, id: item.skuId }))}
          columns={columns}
          caption={t('title')}
          busy={query.isFetching}
          sorting={{ id: search.sortBy, desc: search.sortDirection === 'desc' }}
          onSortChange={(sortBy, sortDirection) =>
            void navigate({
              search: validateInventorySearch({
                ...search,
                page: 0,
                sortBy,
                sortDirection,
              }),
            })
          }
          pagination={pagination}
        />
      )}
    </section>
  )
}

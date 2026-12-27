import { inventoryQueries } from '../api/inventory'
import { InventoryAdjustmentDialog } from '../components/InventoryAdjustmentDialog'
import {
  InventoryAudit,
  InventoryError,
  InventoryProduct,
} from '../components/InventoryFields'
import { useInventoryPagination } from '../components/useInventoryPagination'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { getSessionGeneration } from '@/shared/api/client'
import type {
  InventoryActivity,
  InventoryItem,
} from '@/shared/api/generated/model'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useSearch } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

const route = '/shops/$shopId/inventory/$skuId'

function StockActivity({
  queries,
  skuId,
  entry,
}: {
  queries: ReturnType<typeof inventoryQueries>
  skuId: string
  entry: string
}) {
  const { t, i18n } = useTranslation('inventory')
  const { data: rights } = useWorkspaceCapabilities()
  const { historyPage } = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const query = useQuery(queries.history(skuId, entry, historyPage))
  const pagination = useInventoryPagination(
    t('history'),
    historyPage,
    query.data,
    (page) =>
      void navigate({ search: (prev) => ({ ...prev, historyPage: page }) }),
  )
  useEffect(() => {
    if (!query.data) return
    const last = Math.max(0, query.data.totalPages - 1)
    if (historyPage > last)
      void navigate({
        search: (prev) => ({ ...prev, historyPage: last }),
        replace: true,
      })
  }, [query.data, navigate, historyPage])
  const columns: DataTableColumn<InventoryActivity>[] = [
    {
      id: 'versionAfter',
      header: t('version'),
      rowHeader: true,
      cell: (row) => row.versionAfter,
    },
    {
      id: 'date',
      header: t('date'),
      cell: (row) => (
        <time dateTime={row.createdAt}>
          {new Date(row.createdAt).toLocaleString(i18n.language)}
        </time>
      ),
    },
    {
      id: 'before',
      header: t('before'),
      cell: (row) => row.quantityBefore.toLocaleString(i18n.language),
    },
    {
      id: 'delta',
      header: t('delta'),
      cell: (row) => (
        <strong className="tabular-nums">
          {(row.quantityAfter - row.quantityBefore).toLocaleString(
            i18n.language,
            {
              signDisplay: 'exceptZero',
            },
          )}
        </strong>
      ),
    },
    {
      id: 'after',
      header: t('after'),
      cell: (row) => row.quantityAfter.toLocaleString(i18n.language),
    },
    {
      id: 'reserved',
      header: t('reserved'),
      cell: (row) =>
        row.reservedBefore == null
          ? t('unrecorded')
          : row.reservedBefore + ' → ' + row.reservedAfter,
    },
    {
      id: 'source',
      header: t('source'),
      cell: (row) => (
        <>
          {t(row.source)} {row.orderId}
          {row.caseId && rights?.afterSalesRead && (
            <Link
              className="block text-primary underline"
              to="/shops/$shopId/after-sales/$caseId"
              params={{ shopId: queries.root[3], caseId: row.caseId }}
              search={{
                page: 0,
                size: 20,
                sort: 'createdAt',
                direction: 'desc',
              }}
            >
              {row.caseId}
            </Link>
          )}
        </>
      ),
    },
    {
      id: 'reason',
      header: t('reasonLabel'),
      cell: (row) => t('reason.' + row.operation),
    },
    {
      id: 'note',
      header: t('note'),
      cell: (row) => (
        <span className="block min-w-32 [overflow-wrap:anywhere] whitespace-pre-wrap">
          {row.note ?? '—'}
        </span>
      ),
    },
    { id: 'actor', header: t('actor'), cell: (row) => row.createdBy },
  ]

  return (
    <section className="grid min-w-0 gap-3">
      <h2 className="text-xl font-semibold">{t('history')}</h2>
      {query.isPending ? (
        <p role="status">{t('loading')}</p>
      ) : query.isError ? (
        <InventoryError
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : !query.data.content.length ? (
        <p role="status">{t('historyEmpty')}</p>
      ) : (
        <DataTable
          data={query.data.content.map((row) => ({
            ...row,
            id: String(row.versionAfter),
          }))}
          columns={columns}
          caption={t('history')}
          busy={query.isFetching}
          sorting={{ id: 'versionAfter', desc: true }}
          onSortChange={() => {}}
          pagination={pagination}
        />
      )}
    </section>
  )
}

export function InventoryDetailPage({
  shopId,
  skuId,
  read,
  write,
  productRead,
}: {
  shopId: string
  skuId: string
  read: boolean
  write: boolean
  productRead: boolean
}) {
  const { t, i18n } = useTranslation('inventory')
  const { subject } = useSession()
  const [entry] = useState(() => crypto.randomUUID())
  const [dialog, setDialog] = useState<{ item?: InventoryItem } | null>(null)
  const { historyPage, ...search } = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const client = useQueryClient()
  const queries = inventoryQueries(getSessionGeneration(), subject, shopId)
  const query = useQuery({ ...queries.item(skuId, entry), enabled: read })
  const item = read && query.isSuccess ? query.data : undefined

  function onResolved() {
    if (!read) return
    if (historyPage > 0)
      void navigate({ search: { ...search, historyPage: 0 }, replace: true })
    void client.invalidateQueries({ queryKey: queries.root })
  }

  return (
    <section className="grid min-w-0 gap-6 [overflow-wrap:anywhere]">
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          {t('shop')} /{' '}
          <Link
            className="underline underline-offset-2"
            to="/shops/$shopId/inventory"
            params={{ shopId }}
            search={search}
          >
            {t('title')}
          </Link>{' '}
          / {item?.skuCode ?? skuId}
        </p>
        <h1 className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]">
          {item?.skuCode ?? t(read ? 'detail' : 'adjust')}
        </h1>
        {item && (
          <p>
            <InventoryProduct
              item={item}
              shopId={shopId}
              productRead={productRead}
            />{' '}
            · {t(item.skuStatus)}
          </p>
        )}
      </header>
      {!read ? (
        <p>
          {t('skuId')} {skuId}
        </p>
      ) : query.isPending ? (
        <p role="status">{t('loading')}</p>
      ) : query.isError ? (
        <InventoryError
          error={query.error}
          retry={() => void query.refetch()}
        />
      ) : (
        <dl className="grid gap-4 border-y border-border py-4 min-[47.5rem]:grid-cols-4">
          {(['onHand', 'reserved', 'available'] as const).map((field) => (
            <div key={field}>
              <dt className="text-sm text-muted-foreground">{t(field)}</dt>
              <dd className="text-xl font-semibold tabular-nums">
                {query.data[field].toLocaleString(i18n.language)}
              </dd>
            </div>
          ))}
          <div>
            <dt className="text-sm text-muted-foreground">{t('updated')}</dt>
            <dd>
              <InventoryAudit item={query.data} />
            </dd>
          </div>
        </dl>
      )}
      {write && (!read || item) && (
        <Button
          className="w-fit"
          onClick={() => setDialog(item ? { item } : {})}
        >
          {t('adjust')}
        </Button>
      )}
      {item && <StockActivity queries={queries} entry={entry} skuId={skuId} />}
      {dialog && (
        <InventoryAdjustmentDialog
          shopId={shopId}
          skuId={skuId}
          {...dialog}
          onClose={() => setDialog(null)}
          onResolved={onResolved}
        />
      )}
    </section>
  )
}

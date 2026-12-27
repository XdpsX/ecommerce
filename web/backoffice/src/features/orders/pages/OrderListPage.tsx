import { orderQueries } from '../api/orders'
import { OrderError, PlacedAt } from '../components/OrderFields'
import { money } from '../model/money'
import { validateOrderSearch } from '../model/search'
import { useSession } from '@/features/auth/session'
import { getSessionGeneration } from '@/shared/api/client'
import {
  OrderStatus,
  type OrderSummary,
  PaymentStatus,
} from '@/shared/api/generated/model'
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
import { Copy } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

const route = '/shops/$shopId/orders'
function OrderFilters({
  name,
  onApply,
}: {
  name: string
  onApply: (name: string) => void
}) {
  const { t } = useTranslation('orders')
  const search = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const [q, setQ] = useState(name)
  const [orderId, setOrderId] = useState(search.orderId ?? '')
  const [status, setStatus] = useState<string>(search.status ?? 'all')
  const [paymentStatus, setPayment] = useState<string>(
    search.paymentStatus ?? 'all',
  )
  const [from, setFrom] = useState(search.createdFrom?.slice(0, -1) ?? '')
  const [before, setBefore] = useState(search.createdBefore?.slice(0, -1) ?? '')
  const invalid =
    codePointLength(trimAndNormalizeNfc(q)) > 100 || !validDatabaseText(q)
  const reversed =
    from && before && Date.parse(from + 'Z') >= Date.parse(before + 'Z')
  const defaults = {
    page: 0,
    size: search.size,
    sort: search.sort,
    direction: search.direction,
  }
  const options = (values: string[]) =>
    ['all', ...values].map((value) => ({ value, label: t(value) }))
  const field =
    'min-h-10 min-w-0 rounded-md border border-input bg-background px-3'

  return (
    <form
      aria-label={t('filters')}
      className="grid grid-cols-4 items-end gap-3 border-y border-border py-4 text-[0.8125rem] font-medium max-[68.75rem]:grid-cols-2 max-[32rem]:grid-cols-1"
      onSubmit={(event) => {
        event.preventDefault()
        if (invalid || reversed) return
        onApply(trimAndNormalizeNfc(q))
        void navigate({
          search: validateOrderSearch({
            ...defaults,
            orderId,
            status,
            paymentStatus,
            createdFrom: from + 'Z',
            createdBefore: before + 'Z',
          }),
        })
      }}
    >
      <label className="grid gap-1.5">
        {t('orderId')}
        <SearchInput
          value={orderId}
          pattern={uuidPattern}
          onChange={(e) => setOrderId(e.target.value)}
        />
      </label>
      <label className="grid gap-1.5">
        {t('recipient')}
        <SearchInput
          value={q}
          aria-invalid={invalid}
          onChange={(e) => setQ(e.target.value)}
        />
        {invalid && <span role="alert">{t('limit')}</span>}
      </label>
      <label className="grid gap-1.5">
        {t('status')}
        <SelectField
          options={options(Object.values(OrderStatus))}
          value={status}
          onValueChange={setStatus}
        />
      </label>
      <label className="grid gap-1.5">
        {t('payment')}
        <SelectField
          options={options(Object.values(PaymentStatus))}
          value={paymentStatus}
          onValueChange={setPayment}
        />
      </label>
      <label className="grid gap-1.5">
        {t('from')}
        <input
          type="datetime-local"
          step="any"
          className={field}
          value={from}
          onChange={(e) => setFrom(e.target.value)}
        />
      </label>
      <label className="grid gap-1.5">
        {t('before')}
        <input
          type="datetime-local"
          step="any"
          className={field}
          value={before}
          onChange={(e) => setBefore(e.target.value)}
        />
      </label>
      <div className="flex flex-wrap gap-2 min-[32.01rem]:col-span-2">
        <Button type="submit">{t('apply')}</Button>
        <Button
          variant="outline"
          type="button"
          onClick={() => {
            setQ('')
            setOrderId('')
            setFrom('')
            setBefore('')
            setStatus('all')
            setPayment('all')
            onApply('')
            void navigate({ search: defaults })
          }}
        >
          {t('clear')}
        </Button>
      </div>
      {reversed && <p role="alert">{t('range')}</p>}
    </form>
  )
}

function CopyId({ id }: { id: string }) {
  const { t } = useTranslation('orders')
  const [message, setMessage] = useState('')
  async function copy() {
    try {
      await navigator.clipboard.writeText(id)
      setMessage('copied')
    } catch {
      setMessage('copyFailed')
    }
  }

  return (
    <>
      <Button
        variant="ghost"
        aria-label={t('copy', { id })}
        onClick={() => void copy()}
      >
        <Copy aria-hidden="true" />
      </Button>
      {message && <p role="status">{t(message)}</p>}
    </>
  )
}

export function OrderListPage({
  shopId,
  read,
}: {
  shopId: string
  read: boolean
}) {
  const { t, i18n } = useTranslation('orders')
  const { subject } = useSession()
  const search = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  // Keep recipient text out of browser history and shareable links.
  const [q, setQ] = useState('')
  const query = useQuery({
    ...orderQueries(getSessionGeneration(), subject, shopId).list({
      ...search,
      ...(q ? { q } : {}),
    }),
    enabled: read,
  })
  const { page, size } = search
  useEffect(() => {
    if (!query.data) return
    const last = Math.max(0, query.data.totalPages - 1)
    if (page > last)
      void navigate({
        search: (prev) => ({ ...prev, page: last }),
        replace: true,
      })
  }, [query.data, page, navigate])
  const columns: DataTableColumn<OrderSummary>[] = [
    {
      id: 'orderId',
      header: t('orderId'),
      rowHeader: true,
      cell: (row) => (
        <div className="flex items-center">
          <Link
            className="text-primary underline underline-offset-2"
            to="/shops/$shopId/orders/$orderId"
            params={{ shopId, orderId: row.orderId }}
            search={search}
            aria-label={row.orderId}
          >
            {row.orderId.slice(0, 8)}
          </Link>
          <CopyId id={row.orderId} />
        </div>
      ),
    },
    {
      id: 'createdAt',
      header: t('placed'),
      sortable: true,
      cell: (row) => <PlacedAt order={row} />,
    },
    {
      id: 'recipient',
      header: t('recipient'),
      cell: (row) => (
        <span className="[overflow-wrap:anywhere]">{row.recipientName}</span>
      ),
    },
    {
      id: 'total',
      header: t('total'),
      sortable: true,
      cell: (row) => (
        <span className="tabular-nums">
          {money(row.total, row.currency, i18n.language)}
        </span>
      ),
    },
    { id: 'status', header: t('status'), cell: (row) => t(row.status) },
    {
      id: 'paymentStatus',
      header: t('payment'),
      cell: (row) => t(row.paymentStatus),
    },
    {
      id: 'updated',
      header: t('updated'),
      cell: (row) => (
        <div>
          {new Date(row.updatedAt).toLocaleString(i18n.language)}
          <p className="text-xs [overflow-wrap:anywhere] text-muted-foreground">
            {row.updatedBy}
          </p>
        </div>
      ),
    },
  ]

  return (
    <section className="grid min-w-0 gap-6">
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          {t('shop')} / {t('title')}
        </p>
        <h1 className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight">
          {t('title')}
        </h1>
        <p>{t(read ? 'followUp' : 'known')}</p>
      </header>
      {!read ? (
        <form
          className="grid max-w-md gap-3"
          onSubmit={(event) => {
            event.preventDefault()
            const orderId = new FormData(event.currentTarget).get('orderId')
            if (typeof orderId !== 'string') return
            void navigate({
              to: '/shops/$shopId/orders/$orderId',
              params: { shopId, orderId },
              search,
            })
          }}
        >
          <label>
            {t('orderId')}
            <SearchInput name="orderId" required pattern={uuidPattern} />
          </label>
          <Button type="submit" className="w-fit">
            {t('open')}
          </Button>
        </form>
      ) : (
        <>
          <OrderFilters key={JSON.stringify(search)} name={q} onApply={setQ} />
          {query.isPending ? (
            <p role="status">{t('loading')}</p>
          ) : query.isError ? (
            <OrderError
              error={query.error}
              retry={() => void query.refetch()}
            />
          ) : !query.data.content.length ? (
            <p role="status">{t('empty')}</p>
          ) : (
            <DataTable
              caption={t('title')}
              data={query.data.content.map((row) => ({
                ...row,
                id: row.orderId,
              }))}
              columns={columns}
              busy={query.isFetching}
              sorting={{ id: search.sort, desc: search.direction === 'desc' }}
              onSortChange={(sort, direction) =>
                void navigate({
                  search: validateOrderSearch({
                    ...search,
                    page: 0,
                    sort,
                    direction,
                  }),
                })
              }
              pagination={{
                pageIndex: page,
                pageSize: size,
                pageCount: query.data.totalPages,
                onPageChange: (page) =>
                  void navigate({ search: { ...search, page } }),
                label: t('title'),
                summary: t('summary', {
                  page: page + 1,
                  pages: query.data.totalPages,
                  total: query.data.totalElements,
                }),
                previousLabel: t('previous'),
                nextLabel: t('next'),
              }}
            />
          )}
        </>
      )}
    </section>
  )
}

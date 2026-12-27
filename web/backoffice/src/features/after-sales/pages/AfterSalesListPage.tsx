import { afterSales, type Scope } from '../api/after-sales'
import {
  AfterSalesActionDialog,
  type Editor,
} from '../components/AfterSalesActionDialog'
import { validateAfterSalesSearch } from '../model/search'
import { CopyId } from '@/features/orders/components/CopyId'
import { money } from '@/features/orders/model/money'
import {
  AfterSalesKind,
  AfterSalesState,
  type AfterSalesSummary,
} from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { uuidPattern } from '@/shared/lib/uuid'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useSearch } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

const route = '/shops/$shopId/after-sales'
function Filters() {
  const { t } = useTranslation('afterSales')
  const search = useSearch({ from: route })
  const navigate = useNavigate({ from: route })
  const [caseId, setCaseId] = useState(search.caseId ?? '')
  const [orderId, setOrderId] = useState(search.orderId ?? '')
  const [state, setState] = useState<string>(search.state ?? 'all')
  const [kind, setKind] = useState<string>(search.kind ?? 'all')
  const [from, setFrom] = useState(search.createdFrom?.slice(0, -1) ?? '')
  const [before, setBefore] = useState(search.createdBefore?.slice(0, -1) ?? '')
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
        if (reversed) return

        void navigate({
          search: validateAfterSalesSearch({
            ...defaults,
            orderId,
            caseId,
            state,
            kind,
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
        {t('caseId')}
        <SearchInput
          value={caseId}
          pattern={uuidPattern}
          onChange={(e) => setCaseId(e.target.value)}
        />
      </label>
      <label className="grid gap-1.5">
        {t('state')}
        <SelectField
          options={options(Object.values(AfterSalesState))}
          value={state}
          onValueChange={setState}
        />
      </label>
      <label className="grid gap-1.5">
        {t('kind')}
        <SelectField
          options={options(Object.values(AfterSalesKind))}
          value={kind}
          onValueChange={setKind}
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
            setCaseId('')
            setOrderId('')
            setFrom('')
            setBefore('')
            setState('all')
            setKind('all')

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

export function AfterSalesListPage({ scope }: { scope: Scope }) {
  const { t, i18n } = useTranslation('afterSales')
  const { shopId, read, write } = scope
  const search = useSearch({ from: route })
  const { page, size, orderId } = search
  const navigate = useNavigate({ from: route })
  const api = afterSales(scope)
  const query = useQuery(api.list(search))
  const context = useQuery(api.context(orderId ?? ''))
  const [editor, setEditor] = useState<Editor>()
  useEffect(() => {
    if (!query.data) return
    const last = Math.max(0, query.data.totalPages - 1)
    if (page > last)
      void navigate({
        search: (prev) => ({ ...prev, page: last }),
        replace: true,
      })
  }, [query.data, page, navigate])

  const columns: DataTableColumn<AfterSalesSummary>[] = [
    {
      id: 'caseId',
      header: t('caseId'),
      rowHeader: true,
      cell: (r) => (
        <div className="flex items-center">
          <Link
            className="text-primary underline"
            to="/shops/$shopId/after-sales/$caseId"
            params={{ shopId, caseId: r.caseId }}
            search={search}
            aria-label={r.caseId}
          >
            {r.caseId.slice(0, 8)}
          </Link>
          <CopyId id={r.caseId} />
        </div>
      ),
    },
    {
      id: 'state',
      header: t('state'),
      cell: (r) => (
        <>
          <strong>{t(r.state)}</strong>
          <p>{t(r.kind)}</p>
        </>
      ),
    },
    {
      id: 'orderId',
      header: t('orderId'),
      cell: (r) => (
        <>
          {r.orderId.slice(0, 8)}
          <CopyId id={r.orderId} />
          <p className="[overflow-wrap:anywhere]">{r.recipientName}</p>
        </>
      ),
    },
    {
      id: 'total',
      header: t('total'),
      cell: (r) => money(r.total, r.currency, i18n.language),
    },
    ...(['createdAt', 'updatedAt'] as const).map((id) => ({
      id,
      header: t(id),
      sortable: true,
      cell: (r: AfterSalesSummary) =>
        new Date(r[id]).toLocaleString(i18n.language),
    })),
  ]

  return (
    <section className="grid min-w-0 gap-5 [overflow-wrap:anywhere]">
      <header className="grid gap-2">
        <p className="text-muted-foreground">
          {t('shop')} / {t('title')}
        </p>
        <h1 className="text-[1.75rem] font-[650] tracking-tight">
          {t('title')}
        </h1>
        <p>{t(read ? 'intro' : 'known')}</p>
      </header>
      {write && (
        <div className="flex flex-wrap gap-2">
          <Button
            onClick={() =>
              setEditor({ action: 'OPEN', orderId: orderId ?? '' })
            }
          >
            {t('OPEN_CASE')}
          </Button>
          {!read &&
            (['RECEIVE', 'RECORD_REFUND', 'CANCEL'] as const).map((action) => (
              <Button
                variant="outline"
                key={action}
                onClick={() => setEditor({ action })}
              >
                {t(action)}
              </Button>
            ))}
        </div>
      )}
      {read && (
        <>
          <Filters key={JSON.stringify(search)} />
          {orderId &&
            (context.isSuccess ? (
              <div className="grid gap-1">
                <strong>
                  {context.data.recipientName} ·{' '}
                  {money(
                    context.data.total,
                    context.data.currency,
                    i18n.language,
                  )}
                </strong>
                <p>
                  {t(context.data.status)} · {t(context.data.paymentStatus)} ·{' '}
                  {t(context.data.eligible ? 'eligible' : 'ineligible')}
                </p>
              </div>
            ) : context.isError ? (
              <p role="alert">{t('missing')}</p>
            ) : null)}
          {query.isPending ? (
            <p role="status">{t('loading')}</p>
          ) : query.isError ? (
            <p role="alert">
              {t('missing')}{' '}
              <Button variant="outline" onClick={() => void query.refetch()}>
                {t('retry')}
              </Button>
            </p>
          ) : !query.data.content.length ? (
            <p role="status">{t('empty')}</p>
          ) : (
            <DataTable
              caption={t('title')}
              data={query.data.content.map((row) => ({
                ...row,
                id: row.caseId,
              }))}
              columns={columns}
              busy={query.isFetching}
              sorting={{ id: search.sort, desc: search.direction === 'desc' }}
              onSortChange={(sort, direction) =>
                void navigate({
                  search: validateAfterSalesSearch({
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

      {editor && (
        <AfterSalesActionDialog
          scope={scope}
          editor={editor}
          onClose={() => setEditor(undefined)}
        />
      )}
    </section>
  )
}

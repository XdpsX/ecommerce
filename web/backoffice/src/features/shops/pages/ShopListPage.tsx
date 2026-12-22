import { shopApi, shopDetailOptions, shopKeys, useShopList } from '../api/shops'
import { ShopEditorDialog } from '../components/ShopEditorDialog'
import {
  shopListParams,
  type ShopSearch,
  validateShopSearch,
} from '../model/shopSearch'
import { useSession } from '@/features/auth/session'
import { ApiError } from '@/shared/api/client'
import type { Shop } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate, useSearch } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Filters = {
  q: string
  status?: ShopSearch['status']
  visibility?: ShopSearch['visibility']
}
type EditorState = { shop?: Shop; generation: number }
type ActivationRecovery = Record<string, 'uncertain' | 'reconciled'>

function filtersFrom(search: ShopSearch): Filters {
  return {
    q: search.q ?? '',
    status: search.status,
    visibility: search.visibility,
  }
}

export function ShopListPage() {
  const { t, i18n } = useTranslation('shops')
  const { subject } = useSession()
  const navigate = useNavigate({ from: '/platform/shops' })
  const search = useSearch({ from: '/platform/shops' })
  const queryClient = useQueryClient()
  const query = useShopList(subject, shopListParams(search))
  const [filters, setFilters] = useState(() => filtersFrom(search))
  const [editor, setEditor] = useState<EditorState>()
  const [pageError, setPageError] = useState('')
  const [activationPending, setActivationPending] = useState<string>()
  const [activationRecovery, setActivationRecovery] =
    useState<ActivationRecovery>({})
  const generation = useRef(0)

  useEffect(() => {
    const sync = () =>
      setFilters(
        filtersFrom(
          validateShopSearch(
            Object.fromEntries(new URLSearchParams(window.location.search)),
          ),
        ),
      )
    window.addEventListener('popstate', sync)

    return () => window.removeEventListener('popstate', sync)
  }, [])

  useEffect(() => {
    if (!query.data) return
    const lastPage = Math.max(0, query.data.totalPages - 1)
    if (search.page > lastPage) {
      void navigate({
        search: (previous) => ({ ...previous, page: lastPage }),
        replace: true,
      })
    }
  }, [navigate, query.data, search.page])

  const applyFilters = () =>
    void navigate({
      search: (previous) => {
        const next = { ...previous, page: 0 }
        delete next.q
        delete next.status
        delete next.visibility
        const q = filters.q.trim()

        return {
          ...next,
          ...(q ? { q } : {}),
          ...(filters.status ? { status: filters.status } : {}),
          ...(filters.visibility ? { visibility: filters.visibility } : {}),
        }
      },
    })

  const clearFilters = () => {
    setFilters({ q: '' })
    void navigate({
      search: (previous) => {
        const next = { ...previous, page: 0 }
        delete next.q
        delete next.status
        delete next.visibility

        return next
      },
    })
  }

  const openCreate = () => {
    generation.current++
    setPageError('')
    setEditor({ generation: generation.current })
  }

  const openEdit = async (shop: Shop) => {
    const current = ++generation.current
    setPageError('')
    try {
      const detail = await queryClient.query(
        shopDetailOptions(subject, shop.id),
      )
      if (current === generation.current)
        setEditor({ shop: detail, generation: current })
    } catch (error) {
      if (current === generation.current)
        setPageError(
          error instanceof ApiError && error.status === 403
            ? t('errors.forbidden')
            : t('errors.loadFailed'),
        )
    }
  }

  const closeEditor = (current: number) => {
    if (current !== generation.current) return
    generation.current++
    setEditor(undefined)
  }

  const invalidate = async (id?: string) => {
    await queryClient.invalidateQueries({ queryKey: shopKeys.all(subject) })
    if (id)
      await queryClient.invalidateQueries({
        queryKey: shopKeys.detail(subject, id),
      })
  }

  const activate = async (shop: Shop) => {
    if (!window.confirm(t('actions.activateConfirm'))) return
    setPageError('')
    setActivationPending(shop.id)
    try {
      await shopApi.activate(shop.id, { expectedVersion: shop.version })
      await invalidate(shop.id)
      setActivationRecovery((current) => {
        const next = { ...current }
        delete next[shop.id]

        return next
      })
    } catch (error) {
      if (error instanceof ApiError && error.status === 401)
        setPageError(t('errors.sessionExpired'))
      else if (error instanceof ApiError && error.status === 403)
        setPageError(t('errors.forbidden'))
      else if (error instanceof ApiError && error.status === 409) {
        setPageError(
          t(
            error.code.startsWith('SHOP_')
              ? `errors.${error.code}`
              : 'errors.SHOP_VERSION_CONFLICT',
          ),
        )
        await invalidate(shop.id)
        setActivationRecovery((current) => {
          const next = { ...current }
          delete next[shop.id]

          return next
        })
      } else if (
        error instanceof ApiError &&
        error.status >= 400 &&
        error.status < 500 &&
        error.status !== 408 &&
        error.status !== 425
      ) {
        setPageError(t('errors.request'))
      } else {
        setActivationRecovery((current) => ({
          ...current,
          [shop.id]: 'uncertain',
        }))
        setPageError(
          error instanceof ApiError &&
            error.code === 'SHOP_OWNER_VERIFICATION_UNAVAILABLE'
            ? t('errors.SHOP_OWNER_VERIFICATION_UNAVAILABLE')
            : t('errors.uncertain'),
        )
      }
    } finally {
      setActivationPending(undefined)
    }
  }

  const reconcileActivation = async (id: string) => {
    setPageError('')
    try {
      const current = await queryClient.query({
        ...shopDetailOptions(subject, id),
        staleTime: 0,
      })
      await invalidate(id)
      if (current.status === 'ACTIVE') {
        setActivationRecovery((previous) => {
          const next = { ...previous }
          delete next[id]

          return next
        })
        setPageError(t('feedback.activated'))
      } else {
        setActivationRecovery((previous) => ({
          ...previous,
          [id]: 'reconciled',
        }))
      }
    } catch {
      setPageError(t('errors.loadFailed'))
    }
  }

  const errorStatus = query.error instanceof ApiError ? query.error.status : 0
  const hasFilters = Boolean(search.q || search.status || search.visibility)
  const shops = query.data?.content ?? []
  const columns: DataTableColumn<Shop>[] = [
    {
      id: 'name',
      header: t('fields.name'),
      rowHeader: true,
      sortable: true,
      cell: (shop) => (
        <>
          <span>{shop.name}</span>
          <span className="block text-xs font-normal text-muted-foreground">
            {shop.slug}
          </span>
        </>
      ),
    },
    {
      id: 'owner',
      header: t('fields.owner'),
      cell: (shop) => <span className="font-mono text-xs">{shop.ownerId}</span>,
    },
    {
      id: 'status',
      header: t('fields.status'),
      cell: (shop) => t(`values.${shop.status}`),
    },
    {
      id: 'visibility',
      header: t('fields.visibility'),
      cell: (shop) => t(`values.${shop.visibility}`),
    },
    {
      id: 'updatedAt',
      header: t('fields.updatedAt'),
      sortable: true,
      cell: (shop) => (
        <div className="grid gap-1">
          <time dateTime={shop.updatedAt}>
            {new Date(shop.updatedAt).toLocaleString(i18n.language)}
          </time>
          <span className="font-mono text-xs break-all text-muted-foreground">
            <span className="sr-only">{t('fields.updatedBy')}: </span>
            {shop.updatedBy}
          </span>
        </div>
      ),
    },
    {
      id: 'actions',
      header: <span className="sr-only">{t('list.actions')}</span>,
      cell: (shop) => (
        <div className="flex flex-wrap justify-end gap-2">
          <Button variant="outline" onClick={() => void openEdit(shop)}>
            {t('actions.edit')}
          </Button>
          {shop.status === 'PENDING' && (
            <Button
              variant="outline"
              disabled={
                Boolean(activationPending) ||
                activationRecovery[shop.id] === 'uncertain'
              }
              onClick={() => void activate(shop)}
            >
              {activationPending === shop.id
                ? t('actions.checking')
                : t('actions.activate')}
            </Button>
          )}
          {activationRecovery[shop.id] && (
            <Button
              variant="outline"
              onClick={() => void reconcileActivation(shop.id)}
            >
              {t('actions.reconcile')}
            </Button>
          )}
        </div>
      ),
    },
  ]

  return (
    <section className="grid min-w-0 gap-6" aria-labelledby="shop-list-title">
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="shop-list-title"
            className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]"
          >
            {t('list.title')}
          </h1>
          <p className="mt-1.5 text-muted-foreground">
            {t('list.description')}
          </p>
        </div>
        <Button onClick={openCreate}>{t('actions.create')}</Button>
      </header>
      <section
        className="grid gap-3 border-y border-border py-4"
        aria-label={t('list.filters')}
      >
        <div className="grid grid-cols-[minmax(12rem,1fr)_repeat(2,minmax(9rem,0.45fr))_auto_auto] items-end gap-3 max-[48rem]:grid-cols-2 max-[32rem]:grid-cols-1">
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
            {t('list.searchLabel')}
            <SearchInput
              value={filters.q}
              maxLength={200}
              placeholder={t('list.searchPlaceholder')}
              onChange={(event) =>
                setFilters((current) => ({
                  ...current,
                  q: event.currentTarget.value,
                }))
              }
              onKeyDown={(event) => {
                if (event.key === 'Enter') applyFilters()
              }}
            />
          </label>
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
            {t('list.status')}
            <SelectField
              value={filters.status ?? 'any'}
              options={[
                { value: 'any', label: t('list.anyStatus') },
                { value: 'PENDING', label: t('values.PENDING') },
                { value: 'ACTIVE', label: t('values.ACTIVE') },
              ]}
              onValueChange={(value) =>
                setFilters((current) => ({
                  ...current,
                  status:
                    value === 'any' ? undefined : (value as Filters['status']),
                }))
              }
            />
          </label>
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
            {t('list.visibility')}
            <SelectField
              value={filters.visibility ?? 'any'}
              options={[
                { value: 'any', label: t('list.anyVisibility') },
                { value: 'PUBLIC', label: t('values.PUBLIC') },
                { value: 'PRIVATE', label: t('values.PRIVATE') },
              ]}
              onValueChange={(value) =>
                setFilters((current) => ({
                  ...current,
                  visibility:
                    value === 'any'
                      ? undefined
                      : (value as Filters['visibility']),
                }))
              }
            />
          </label>
          <Button onClick={applyFilters}>{t('actions.search')}</Button>
          <Button
            variant="outline"
            onClick={clearFilters}
            disabled={!hasFilters}
          >
            {t('actions.clear')}
          </Button>
        </div>
      </section>
      {pageError && (
        <p
          className="rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive"
          role="alert"
        >
          {pageError}
        </p>
      )}
      {query.isLoading ? (
        <div
          className="grid gap-2.5"
          role="status"
          aria-label={t('list.loading')}
        >
          <span className="h-11 animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
          <span className="h-11 w-[88%] animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
        </div>
      ) : query.isError ? (
        <div className="grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8">
          <h2 className="m-0 text-xl font-semibold">
            {errorStatus === 403
              ? t('list.readForbiddenTitle')
              : t('list.unavailable')}
          </h2>
          <p className="m-0 text-sm text-muted-foreground">
            {errorStatus === 403
              ? t('list.readForbidden')
              : t('list.unavailable')}
          </p>
          <Button variant="outline" onClick={() => void query.refetch()}>
            {t('list.retry')}
          </Button>
        </div>
      ) : shops.length === 0 ? (
        <p className="border-y border-border bg-card px-6 py-8 text-sm text-muted-foreground">
          {hasFilters ? t('list.noResults') : t('list.empty')}
        </p>
      ) : (
        <DataTable
          data={shops}
          columns={columns}
          caption={t('list.caption')}
          busy={query.isFetching}
          sorting={{ id: search.sortBy, desc: search.sortDirection === 'desc' }}
          onSortChange={(id, direction) =>
            void navigate({
              search: (previous) => ({
                ...previous,
                sortBy: id as ShopSearch['sortBy'],
                sortDirection: direction,
                page: 0,
              }),
            })
          }
          pagination={{
            pageIndex: search.page,
            pageSize: search.size,
            pageCount: query.data?.totalPages ?? 0,
            onPageChange: (page) =>
              void navigate({ search: (previous) => ({ ...previous, page }) }),
            label: t('list.caption'),
            summary: t('list.pageSummary', {
              page: search.page + 1,
              pages: Math.max(1, query.data?.totalPages ?? 0),
              total: query.data?.totalElements ?? 0,
            }),
            previousLabel: t('actions.previous'),
            nextLabel: t('actions.next'),
          }}
        />
      )}
      {editor && (
        <ShopEditorDialog
          key={editor.generation}
          shop={editor.shop}
          onClose={() => closeEditor(editor.generation)}
          onSaved={() => {
            void invalidate(editor.shop?.id)
            closeEditor(editor.generation)
          }}
        />
      )}
    </section>
  )
}

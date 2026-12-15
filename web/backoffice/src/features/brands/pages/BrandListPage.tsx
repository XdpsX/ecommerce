import { brandDetailOptions, useBrandList } from '../api/brands'
import { BrandDeleteDialog } from '../components/BrandDeleteDialog'
import { BrandFormDialog } from '../components/BrandFormDialog'
import {
  brandListParams,
  type BrandSearch,
  validateBrandSearch,
} from '../model/brandSearch'
import { useSession } from '@/features/auth'
import { MediaImageThumbnail } from '@/features/media'
import { ApiError } from '@/shared/api/client'
import type { Brand } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate, useSearch } from '@tanstack/react-router'
import { Pencil, Trash2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

const emptyBrands: Brand[] = []

type Editor =
  | { kind: 'create'; generation: number }
  | { kind: 'edit'; brand: Brand; generation: number }
type Filters = {
  q: string
  status?: BrandSearch['status']
  visibility?: BrandSearch['visibility']
}
function filtersFrom(search: BrandSearch): Filters {
  return {
    q: search.q ?? '',
    status: search.status,
    visibility: search.visibility,
  }
}

export function BrandListPage() {
  const { t, i18n } = useTranslation('brands')
  const { subject, displayName } = useSession()
  const navigate = useNavigate({ from: '/brands' })
  const search = useSearch({ from: '/brands' })
  const queryClient = useQueryClient()
  const params = brandListParams(search)
  const query = useBrandList(params)
  const [filters, setFilters] = useState(() => filtersFrom(search))
  const [editor, setEditor] = useState<Editor>()
  const [deleteTarget, setDeleteTarget] = useState<Brand>()
  const [pageError, setPageError] = useState('')
  const detailGeneration = useRef(0)
  const editorGeneration = useRef(0)

  useEffect(() => {
    const sync = () =>
      setFilters(
        filtersFrom(
          validateBrandSearch(
            Object.fromEntries(new URLSearchParams(window.location.search)),
          ),
        ),
      )
    window.addEventListener('popstate', sync)

    return () => window.removeEventListener('popstate', sync)
  }, [])
  useEffect(() => {
    if (!query.data) return
    const last = Math.max(0, query.data.totalPages - 1)
    if (search.page > last)
      void navigate({
        search: (previous) => ({ ...previous, page: last }),
        replace: true,
      })
  }, [navigate, query.data, search.page])

  const apply = () =>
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
  const clear = () => {
    setFilters({ q: '', status: undefined, visibility: undefined })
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
  const sort = (sortBy: 'name' | 'updatedAt', direction: 'asc' | 'desc') =>
    void navigate({
      search: (previous) => ({
        ...previous,
        sortBy,
        sortDirection: direction,
        page: 0,
      }),
    })
  const openEdit = async (id: string) => {
    const token = ++detailGeneration.current
    setPageError('')
    try {
      const brand = await queryClient.query(brandDetailOptions(id))
      if (token === detailGeneration.current)
        setEditor({
          kind: 'edit',
          brand,
          generation: ++editorGeneration.current,
        })
    } catch (cause) {
      if (token === detailGeneration.current)
        setPageError(
          cause instanceof ApiError && cause.status === 403
            ? t('errors.readForbidden')
            : t('errors.loadFailed'),
        )
    }
  }
  const closeEditor = (generation: number) => {
    if (generation !== editorGeneration.current) return
    editorGeneration.current++
    detailGeneration.current++
    setEditor(undefined)
  }
  const errorStatus = query.error instanceof ApiError ? query.error.status : 0
  const hasFilters = Boolean(search.q || search.status || search.visibility)

  const columns: DataTableColumn<Brand>[] = [
    {
      id: 'logo',
      header: t('fields.logo'),
      cell: (brand) => (
        <>
          <MediaImageThumbnail
            fit="contain"
            assetId={brand.logoAssetId}
            label={t('logo.thumbnail')}
            alt={t('logo.thumbnailAlt')}
            unavailable={t('logo.unavailable')}
            loading={t('logo.loadingPreview')}
            empty={t('logo.noPreview')}
          />
        </>
      ),
    },
    {
      id: 'name',
      header: t('fields.name'),
      rowHeader: true,
      sortable: true,
      sortDescFirst: false,
      cell: (brand) => (
        <>
          <span>{brand.name}</span>
          <span className="block text-xs font-normal text-muted-foreground">
            {brand.slug}
          </span>
        </>
      ),
    },
    {
      id: 'status',
      header: t('fields.status'),
      cell: (brand) => <>{t(`values.${brand.status}`)}</>,
    },
    {
      id: 'visibility',
      header: t('fields.visibility'),
      cell: (brand) => <>{t(`values.${brand.visibility}`)}</>,
    },
    {
      id: 'updatedAt',
      header: t('fields.updatedAt'),
      sortable: true,
      sortDescFirst: false,
      cell: (brand) => (
        <div className="grid gap-1">
          <span className="text-xs text-muted-foreground">
            {brand.updatedBy === subject && displayName
              ? displayName
              : brand.updatedBy || t('values.unknown')}
          </span>
          <time dateTime={brand.updatedAt}>
            {new Date(brand.updatedAt).toLocaleString(i18n.language)}
          </time>
        </div>
      ),
    },
    {
      id: 'actions',
      header: <span className="sr-only">{t('list.actions')}</span>,
      cell: (brand) => (
        <>
          <div className="flex justify-end gap-2">
            <Button
              variant="ghost"
              size="icon-lg"
              aria-label={t('actions.editBrand', { name: brand.name })}
              onClick={() => void openEdit(brand.id)}
            >
              <Pencil aria-hidden="true" />
            </Button>
            <Button
              variant="ghost"
              size="icon-lg"
              aria-label={t('actions.deleteBrand', { name: brand.name })}
              onClick={() => {
                detailGeneration.current++
                setDeleteTarget(brand)
              }}
            >
              <Trash2 aria-hidden="true" />
            </Button>
          </div>
        </>
      ),
    },
  ]

  return (
    <section className="grid min-w-0 gap-6" aria-labelledby="brand-list-title">
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="brand-list-title"
            className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]"
          >
            {t('list.title')}
          </h1>
          <p className="mt-1.5 text-muted-foreground">
            {t('list.description')}
          </p>
        </div>
        <Button
          onClick={() => {
            detailGeneration.current++
            setEditor({
              kind: 'create',
              generation: ++editorGeneration.current,
            })
          }}
        >
          {t('actions.create')}
        </Button>
      </header>
      <section
        className="grid gap-3 border-y border-border py-4"
        aria-label={t('list.filters')}
      >
        <div className="grid grid-cols-[minmax(12rem,1fr)_repeat(2,minmax(9rem,0.45fr))_auto_auto] items-end gap-3 max-[68.75rem]:grid-cols-2 max-[32rem]:grid-cols-1">
          <label className="grid gap-1.5 text-[0.8125rem] font-medium max-[68.75rem]:col-span-2 max-[32rem]:col-span-1">
            {t('list.search')}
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
                if (event.key === 'Enter') apply()
              }}
            />
          </label>
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
            {t('fields.status')}
            <SelectField
              value={filters.status ?? 'any'}
              options={[
                { value: 'any', label: t('list.anyStatus') },
                { value: 'ACTIVE', label: t('values.ACTIVE') },
                { value: 'INACTIVE', label: t('values.INACTIVE') },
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
            {t('fields.visibility')}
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
          <Button className="max-[68.75rem]:justify-self-start" onClick={apply}>
            {t('list.searchAction')}
          </Button>
          <Button
            variant="outline"
            className="max-[68.75rem]:justify-self-start"
            onClick={clear}
            disabled={!hasFilters}
          >
            {t('list.clearFilters')}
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
          <span className="h-11 w-[72%] animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
        </div>
      ) : query.isError ? (
        <div className="grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8">
          <h2 className="m-0 text-xl font-semibold">
            {errorStatus === 403
              ? t('errors.readForbiddenTitle')
              : t('errors.loadFailed')}
          </h2>
          <p className="m-0 text-muted-foreground">
            {errorStatus === 403
              ? t('errors.readForbidden')
              : t('errors.request')}
          </p>
          <Button variant="outline" onClick={() => void query.refetch()}>
            {t('actions.retry')}
          </Button>
        </div>
      ) : query.data?.content.length === 0 ? (
        <div className="grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8">
          <h2 className="m-0 text-xl font-semibold">
            {hasFilters ? t('list.noResults') : t('list.emptyTitle')}
          </h2>
          <p className="m-0 text-muted-foreground">
            {hasFilters
              ? t('list.noResultsDescription')
              : t('list.emptyDescription')}
          </p>
          {!hasFilters && (
            <Button
              onClick={() => {
                detailGeneration.current++
                setEditor({
                  kind: 'create',
                  generation: ++editorGeneration.current,
                })
              }}
            >
              {t('actions.createFirst')}
            </Button>
          )}
        </div>
      ) : (
        <>
          <DataTable
            data={query.data?.content ?? emptyBrands}
            columns={columns}
            busy={query.isFetching}
            caption={t('list.pageSummary', {
              page: search.page + 1,
              pages: query.data?.totalPages ?? 1,
              total: query.data?.totalElements ?? 0,
            })}
            sorting={{
              id: search.sortBy ?? 'createdAt',
              desc: search.sortDirection !== 'asc',
            }}
            onSortChange={(id, direction) => {
              if (id === 'name' || id === 'updatedAt') sort(id, direction)
            }}
            pagination={{
              pageIndex: search.page,
              pageSize: search.size,
              pageCount: query.data?.totalPages ?? 0,
              onPageChange: (page) =>
                void navigate({
                  search: (previous) => ({ ...previous, page }),
                }),
              label: t('list.pagination'),
              summary: t('list.pageSummary', {
                page: search.page + 1,
                pages: query.data?.totalPages ?? 0,
                total: query.data?.totalElements ?? 0,
              }),
              previousLabel: t('actions.previous'),
              nextLabel: t('actions.next'),
            }}
          />
        </>
      )}
      {editor && (
        <BrandFormDialog
          key={editor.kind === 'edit' ? editor.brand.id : 'create'}
          {...(editor.kind === 'edit' ? { brand: editor.brand } : {})}
          onClose={() => closeEditor(editor.generation)}
          onSaved={() => closeEditor(editor.generation)}
        />
      )}
      {deleteTarget && (
        <BrandDeleteDialog
          brand={deleteTarget}
          onClose={() => setDeleteTarget(undefined)}
          onDeleted={() => {
            setDeleteTarget(undefined)
            void query.refetch()
          }}
        />
      )}
    </section>
  )
}

import {
  categoryStructureOptions,
  invalidateCategories,
  useCategoryList,
} from '../api/categories'
import { CategoryDeleteDialog } from '../components/CategoryDeleteDialog'
import { CategoryFormDialog } from '../components/CategoryFormDialog'
import { CategoryImageThumbnail } from '../components/CategoryImageThumbnail'
import { CategoryParentPicker } from '../components/CategoryParentPicker'
import type { CategorySearch } from '../model/categorySearch'
import {
  categoryListParams,
  validateCategorySearch,
} from '../model/categorySearch'
import { ApiError } from '@/shared/api/client'
import { deleteCategory, getCategory } from '@/shared/api/generated/backoffice'
import type { Category } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button, buttonVariants } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useSearch } from '@tanstack/react-router'
import { ChevronDown } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

type FilterDraft = {
  q: string
  status: CategorySearch['status']
  visibility: CategorySearch['visibility']
  hierarchy: 'all' | 'roots' | 'parent' | 'subtree'
  parentId: string
  rootId: string
}

const filterLabelClass =
  'grid min-w-36 flex-[1_1_9rem] gap-1.5 text-[0.8125rem] font-medium text-foreground'
const categoryStateClass =
  'grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8'
const categoryAlertClass =
  'rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive'
const categorySkeletonClass =
  'h-11 animate-pulse rounded-md bg-muted motion-reduce:animate-none'

function draftFromSearch(search: CategorySearch): FilterDraft {
  return {
    q: search.q ?? '',
    status: search.status,
    visibility: search.visibility,
    hierarchy: search.parentId
      ? 'parent'
      : search.rootId
        ? 'subtree'
        : search.rootsOnly
          ? 'roots'
          : 'all',
    parentId: search.parentId ?? '',
    rootId: search.rootId ?? '',
  }
}

export function CategoryListPage() {
  const { t, i18n } = useTranslation('categories')
  const navigate = useNavigate({ from: '/categories' })
  const search = useSearch({ from: '/categories' })
  const queryClient = useQueryClient()
  const params = categoryListParams(search)
  const categories = useCategoryList(params)
  const [filterDraft, setFilterDraft] = useState(() => draftFromSearch(search))
  const [filtersOpen, setFiltersOpen] = useState(() =>
    Boolean(
      search.q ||
      search.status ||
      search.visibility ||
      search.parentId ||
      search.rootId ||
      search.rootsOnly,
    ),
  )
  const [editing, setEditing] = useState<Category>()
  const [creating, setCreating] = useState(false)
  const [pageError, setPageError] = useState('')
  const [deletingId, setDeletingId] = useState<string>()
  const [deletePending, setDeletePending] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<Category>()
  const [deleteError, setDeleteError] = useState('')

  useEffect(() => {
    const syncDraftFromHistory = () => {
      const historySearch = validateCategorySearch(
        Object.fromEntries(new URLSearchParams(window.location.search)),
      )
      setFilterDraft(draftFromSearch(historySearch))
      setFiltersOpen(
        Boolean(
          historySearch.q ||
          historySearch.status ||
          historySearch.visibility ||
          historySearch.parentId ||
          historySearch.rootId ||
          historySearch.rootsOnly,
        ),
      )
    }
    window.addEventListener('popstate', syncDraftFromHistory)

    return () => window.removeEventListener('popstate', syncDraftFromHistory)
  }, [])

  useEffect(() => {
    const result = categories.data
    if (!result) return
    const lastPage = Math.max(0, result.totalPages - 1)
    if ((search.page ?? 0) > lastPage) {
      void navigate({
        search: (previous) => ({ ...previous, page: lastPage }),
        replace: true,
      })
    }
  }, [categories.data, navigate, search.page])

  const applyFilters = () =>
    navigate({
      search: (previous) => {
        const next = { ...previous }
        delete next.q
        delete next.status
        delete next.visibility
        delete next.rootsOnly
        delete next.parentId
        delete next.rootId
        const query = filterDraft.q.trim()
        const selectedParent =
          filterDraft.hierarchy === 'parent' ? filterDraft.parentId : ''
        const selectedRoot =
          filterDraft.hierarchy === 'subtree' ? filterDraft.rootId : ''

        return {
          ...next,
          ...(query ? { q: query } : {}),
          ...(filterDraft.status ? { status: filterDraft.status } : {}),
          ...(filterDraft.visibility
            ? { visibility: filterDraft.visibility }
            : {}),
          ...(filterDraft.hierarchy === 'roots' ? { rootsOnly: true } : {}),
          ...(selectedParent ? { parentId: selectedParent } : {}),
          ...(selectedRoot ? { rootId: selectedRoot } : {}),
          page: 0,
        }
      },
    })

  const clearFilters = () => {
    setFilterDraft({
      q: '',
      status: undefined,
      visibility: undefined,
      hierarchy: 'all',
      parentId: '',
      rootId: '',
    })
    void navigate({
      search: (previous) => {
        const next = { ...previous }
        delete next.q
        delete next.status
        delete next.visibility
        delete next.rootsOnly
        delete next.parentId
        delete next.rootId

        return { ...next, page: 0 }
      },
    })
  }

  const sortByHeader = (
    sortBy: 'name' | 'updatedAt',
    direction: 'asc' | 'desc',
  ) => {
    void navigate({
      search: (previous) => ({
        ...previous,
        sortBy,
        sortDirection: direction,
        page: 0,
      }),
    })
  }

  const errorStatus =
    categories.error instanceof ApiError ? categories.error.status : 0
  const hasListFilters = Boolean(
    search.q ||
    search.status ||
    search.visibility ||
    search.parentId ||
    search.rootId ||
    search.rootsOnly,
  )
  const activeFilterCount = [
    search.q,
    search.status,
    search.visibility,
    search.parentId || search.rootId || search.rootsOnly,
  ].filter(Boolean).length
  const parentName = (category: Category) => {
    if (!category.parentId) return t('values.root')
    const breadcrumb = (category as Category & { breadcrumb?: string[] })
      .breadcrumb
    if (breadcrumb?.length) return breadcrumb.slice(0, -1).join(' / ')

    return t('values.parentUnavailable')
  }

  const openEdit = async (id: string) => {
    try {
      setEditing(await getCategory(id))
    } catch (error) {
      setPageError(
        error instanceof ApiError && error.status === 403
          ? t('errors.forbidden')
          : t('errors.request'),
      )
    }
  }

  const confirmDelete = async () => {
    if (!deleteTarget) return
    const category = deleteTarget
    setDeletingId(category.id)
    setDeletePending(true)
    setDeleteError('')
    try {
      const snapshot = await queryClient.query(categoryStructureOptions())
      await deleteCategory(category.id, {
        expectedVersion: category.version,
        expectedStructureRevision: snapshot.structureRevision,
      })
      setDeleteTarget(undefined)
      toast.success(t('feedback.deleted', { name: category.name }))
      await invalidateCategories(queryClient)
    } catch (error) {
      setDeleteError(
        error instanceof ApiError && error.status === 403
          ? t('errors.forbidden')
          : t('errors.deleteConflict'),
      )
      await invalidateCategories(queryClient)
    } finally {
      setDeletingId(undefined)
      setDeletePending(false)
    }
  }

  const saved = async () => {
    toast.success(t(editing ? 'feedback.updated' : 'feedback.created'))
    setCreating(false)
    setEditing(undefined)
    await invalidateCategories(queryClient)
  }

  const columns: DataTableColumn<Category>[] = [
    {
      id: 'image',
      header: <span className="sr-only">{t('image.title')}</span>,
      cell: (category) => (
        <>
          <CategoryImageThumbnail assetId={category.imageAssetId} />
        </>
      ),
    },
    {
      id: 'name',
      header: t('fields.name'),
      rowHeader: true,
      sortable: true,
      sortDescFirst: false,
      cell: (category) => (
        <>
          <span className="block">{category.name}</span>
          <span className="block text-xs font-normal text-muted-foreground">
            {category.slug}
          </span>
        </>
      ),
    },
    {
      id: 'parent',
      header: t('fields.parent'),
      cell: (category) => <>{parentName(category)}</>,
    },
    {
      id: 'status',
      header: t('fields.status'),
      cell: (category) => (
        <>
          <span
            className={`inline-flex rounded-md bg-muted px-2 py-1 text-xs whitespace-nowrap text-muted-foreground ${category.status === 'ACTIVE' ? 'text-primary' : ''}`}
          >
            {t(`values.${category.status}`)}
          </span>
        </>
      ),
    },
    {
      id: 'visibility',
      header: t('fields.visibility'),
      cell: (category) => <>{t(`values.${category.visibility}`)}</>,
    },
    {
      id: 'effective',
      header: t('list.effective'),
      cell: (category) => (
        <>
          {category.effectivelyVisible
            ? t('values.visible')
            : t('values.hidden')}
        </>
      ),
    },
    {
      id: 'updatedAt',
      header: t('fields.updatedAt'),
      sortable: true,
      sortDescFirst: true,
      cell: (category) => (
        <div className="grid gap-1">
          <time dateTime={category.updatedAt}>
            {new Intl.DateTimeFormat(i18n.language, {
              dateStyle: 'medium',
            }).format(new Date(category.updatedAt))}
          </time>
          <span className="text-xs font-normal break-all text-muted-foreground">
            <span className="sr-only">{t('fields.updatedBy')}: </span>
            {category.updatedBy}
          </span>
        </div>
      ),
    },
    {
      id: 'actions',
      header: <span className="sr-only">{t('list.actions')}</span>,
      cell: (category) => (
        <>
          <div className="flex flex-wrap items-center justify-start gap-3">
            <Button
              variant="outline"
              onClick={() => void openEdit(category.id)}
            >
              {t('actions.edit')}
            </Button>
            <Button
              variant="destructive"
              disabled={deletePending}
              onClick={() => {
                setDeleteError('')
                setDeleteTarget(category)
              }}
            >
              {deletingId === category.id
                ? t('actions.deleting')
                : t('actions.delete')}
            </Button>
          </div>
        </>
      ),
    },
  ]

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="category-list-title"
    >
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="category-list-title"
            className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]"
          >
            {t('list.title')}
          </h1>
          <p className="mt-1.5 text-muted-foreground">
            {t('list.description')}
          </p>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3 max-[48rem]:w-full max-[32rem]:*:flex-1">
          <Link
            className={buttonVariants({ variant: 'secondary' })}
            to="/categories/structure"
          >
            {t('actions.viewStructure')}
          </Link>
          <Button
            type="button"
            onClick={() => {
              setCreating(true)
            }}
          >
            {t('actions.create')}
          </Button>
        </div>
      </header>

      <section
        className="my-3 border-y border-border"
        aria-label={t('list.filters')}
      >
        <div className="flex items-center justify-between gap-4 py-3">
          <div>
            <h2 className="m-0 text-[0.9375rem] font-semibold">
              {t('list.filters')}
            </h2>
            <p className="mt-0.5 text-xs text-muted-foreground">
              {activeFilterCount > 0
                ? t('list.activeFilters', { count: activeFilterCount })
                : t('list.noActiveFilters')}
            </p>
          </div>
          <Button
            type="button"
            variant="outline"
            aria-expanded={filtersOpen}
            aria-controls="category-filter-fields"
            onClick={() => setFiltersOpen((open) => !open)}
          >
            {filtersOpen ? t('list.hideFilters') : t('list.showFilters')}
            <ChevronDown
              aria-hidden="true"
              className={`size-4 transition-transform duration-150 motion-reduce:transition-none ${filtersOpen ? 'rotate-180' : ''}`}
            />
          </Button>
        </div>
        {filtersOpen && (
          <form
            id="category-filter-fields"
            className="flex flex-wrap items-end gap-3 border-y border-border py-4 max-[48rem]:items-stretch"
            onSubmit={(event) => {
              event.preventDefault()
              void applyFilters()
            }}
          >
            <label
              className={`${filterLabelClass} flex-[2_1_16rem] max-[48rem]:flex-initial max-[48rem]:basis-32`}
            >
              <span>{t('list.search')}</span>
              <SearchInput
                placeholder={t('list.searchPlaceholder')}
                value={filterDraft.q}
                maxLength={200}
                onChange={(event) => {
                  const q = event.currentTarget.value
                  setFilterDraft((draft) => ({ ...draft, q }))
                }}
              />
            </label>
            <label className={`${filterLabelClass} max-[48rem]:basis-32`}>
              <span>{t('fields.status')}</span>
              <SelectField
                value={filterDraft.status ?? ''}
                onValueChange={(value) => {
                  const status = (value || undefined) as FilterDraft['status']
                  setFilterDraft((draft) => ({ ...draft, status }))
                }}
                options={[
                  { value: '', label: t('list.anyStatus') },
                  ...['ACTIVE', 'INACTIVE'].map((value) => ({
                    value,
                    label: t(`values.${value}`),
                  })),
                ]}
              />
            </label>
            <label className={`${filterLabelClass} max-[48rem]:basis-32`}>
              <span>{t('fields.visibility')}</span>
              <SelectField
                value={filterDraft.visibility ?? ''}
                onValueChange={(value) => {
                  const visibility = (value ||
                    undefined) as FilterDraft['visibility']
                  setFilterDraft((draft) => ({ ...draft, visibility }))
                }}
                options={[
                  { value: '', label: t('list.anyVisibility') },
                  ...['PUBLIC', 'PRIVATE'].map((value) => ({
                    value,
                    label: t(`values.${value}`),
                  })),
                ]}
              />
            </label>
            <label className={`${filterLabelClass} max-[48rem]:basis-32`}>
              <span>{t('list.hierarchy')}</span>
              <SelectField
                value={filterDraft.hierarchy}
                onValueChange={(value) => {
                  const hierarchy = value as FilterDraft['hierarchy']
                  setFilterDraft((draft) => ({ ...draft, hierarchy }))
                }}
                options={[
                  { value: 'all', label: t('list.allCategories') },
                  { value: 'roots', label: t('list.rootCategories') },
                  { value: 'parent', label: t('list.directChildren') },
                  { value: 'subtree', label: t('list.subtree') },
                ]}
              />
            </label>
            {(filterDraft.hierarchy === 'parent' ||
              filterDraft.hierarchy === 'subtree') && (
              <CategoryParentPicker
                value={
                  filterDraft.hierarchy === 'parent'
                    ? filterDraft.parentId
                    : filterDraft.rootId
                }
                categoryName=""
                allowRoot={false}
                label={t('list.category')}
                onChange={(categoryId) =>
                  setFilterDraft((draft) =>
                    draft.hierarchy === 'parent'
                      ? { ...draft, parentId: categoryId }
                      : { ...draft, rootId: categoryId },
                  )
                }
              />
            )}
            <div className="flex items-end gap-2 pb-0.5">
              <Button type="submit">{t('list.searchAction')}</Button>
              <Button type="button" variant="outline" onClick={clearFilters}>
                {t('list.clearFilters')}
              </Button>
            </div>
          </form>
        )}
      </section>

      {pageError && (
        <p className={categoryAlertClass} role="alert">
          {pageError}
        </p>
      )}
      {errorStatus === 403 ? (
        <div className={categoryStateClass} role="status">
          <h2 className="m-0 text-2xl font-semibold tracking-tight">
            {t('errors.readForbiddenTitle')}
          </h2>
          <p className="mt-1.5 text-muted-foreground">
            {t('errors.forbidden')}
          </p>
        </div>
      ) : categories.isPending ? (
        <div className="grid gap-2.5" aria-label={t('list.loading')}>
          <span className={categorySkeletonClass} />
          <span className={`${categorySkeletonClass} w-[88%]`} />
          <span className={`${categorySkeletonClass} w-[72%]`} />
        </div>
      ) : categories.isError ? (
        <div className={categoryStateClass} role="alert">
          <h2 className="m-0 text-2xl font-semibold tracking-tight">
            {t('errors.loadFailed')}
          </h2>
          <p className="mt-1.5 text-muted-foreground">{t('errors.request')}</p>
          <Button variant="secondary" onClick={() => void categories.refetch()}>
            {t('actions.retry')}
          </Button>
        </div>
      ) : categories.data.content.length === 0 ? (
        <div className={categoryStateClass}>
          <h2 className="m-0 text-2xl font-semibold tracking-tight">
            {hasListFilters ? t('list.noResults') : t('list.emptyTitle')}
          </h2>
          <p className="mt-1.5 text-muted-foreground">
            {hasListFilters
              ? t('list.noResultsDescription')
              : t('list.emptyDescription')}
          </p>
          {!hasListFilters && (
            <Button onClick={() => setCreating(true)}>
              {t('actions.createFirst')}
            </Button>
          )}
        </div>
      ) : (
        <>
          <DataTable
            data={categories.data.content}
            columns={columns}
            busy={categories.isFetching}
            caption={
              search.sortBy === 'createdAt'
                ? t('list.defaultSort')
                : t('list.sortedBy', {
                    field:
                      search.sortBy === 'name'
                        ? t('fields.name')
                        : t('fields.updatedAt'),
                    direction: t(
                      `list.${search.sortDirection === 'asc' ? 'ascending' : 'descending'}`,
                    ),
                  })
            }
            sorting={{
              id: search.sortBy ?? 'createdAt',
              desc: search.sortDirection !== 'asc',
            }}
            onSortChange={(id, direction) => {
              if (id === 'name' || id === 'updatedAt')
                sortByHeader(id, direction)
            }}
            pagination={{
              pageIndex: search.page ?? 0,
              pageSize: search.size ?? 20,
              pageCount: categories.data.totalPages,
              onPageChange: (page) =>
                void navigate({
                  search: (previous) => ({ ...previous, page }),
                }),
              label: t('list.pagination'),
              summary: t('list.pageSummary', {
                page: (search.page ?? 0) + 1,
                pages: categories.data.totalPages,
                total: categories.data.totalElements,
              }),
              previousLabel: t('actions.previous'),
              nextLabel: t('actions.next'),
            }}
          />
        </>
      )}

      {(creating || editing) && (
        <CategoryFormDialog
          key={editing?.id ?? 'create'}
          {...(editing ? { category: editing } : {})}
          onClose={() => {
            setCreating(false)
            setEditing(undefined)
          }}
          onSaved={() => void saved()}
        />
      )}
      <CategoryDeleteDialog
        open={Boolean(deleteTarget)}
        categoryName={deleteTarget?.name ?? ''}
        pending={deletePending}
        errorMessage={deleteError}
        onCancel={() => {
          if (deletePending) return
          setDeleteError('')
          setDeleteTarget(undefined)
        }}
        onConfirm={() => void confirmDelete()}
      />
    </section>
  )
}

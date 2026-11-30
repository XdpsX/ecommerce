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
import { Button, buttonVariants } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useSearch } from '@tanstack/react-router'
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronDown } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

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
const filterControlClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-2.5 py-2 text-sm text-foreground focus-visible:border-ring focus-visible:outline-3 focus-visible:outline-ring/30 focus-visible:outline-offset-1'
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

  const sortByHeader = (sortBy: 'name' | 'updatedAt') => {
    const direction =
      search.sortBy === sortBy
        ? search.sortDirection === 'asc'
          ? 'desc'
          : 'asc'
        : sortBy === 'name'
          ? 'asc'
          : 'desc'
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
      await invalidateCategories(queryClient)
      setDeleteTarget(undefined)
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
    setCreating(false)
    setEditing(undefined)
    await invalidateCategories(queryClient)
  }

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="category-list-title"
    >
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="category-list-title"
            className="m-0 text-2xl font-semibold tracking-tight"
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
          <Button type="button" onClick={() => setCreating(true)}>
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
              <select
                className={filterControlClass}
                value={filterDraft.status ?? ''}
                onChange={(event) => {
                  const status = (event.currentTarget.value ||
                    undefined) as FilterDraft['status']
                  setFilterDraft((draft) => ({ ...draft, status }))
                }}
              >
                <option value="">{t('list.anyStatus')}</option>
                <option value="ACTIVE">{t('values.ACTIVE')}</option>
                <option value="INACTIVE">{t('values.INACTIVE')}</option>
              </select>
            </label>
            <label className={`${filterLabelClass} max-[48rem]:basis-32`}>
              <span>{t('fields.visibility')}</span>
              <select
                className={filterControlClass}
                value={filterDraft.visibility ?? ''}
                onChange={(event) => {
                  const visibility = (event.currentTarget.value ||
                    undefined) as FilterDraft['visibility']
                  setFilterDraft((draft) => ({ ...draft, visibility }))
                }}
              >
                <option value="">{t('list.anyVisibility')}</option>
                <option value="PUBLIC">{t('values.PUBLIC')}</option>
                <option value="PRIVATE">{t('values.PRIVATE')}</option>
              </select>
            </label>
            <label className={`${filterLabelClass} max-[48rem]:basis-32`}>
              <span>{t('list.hierarchy')}</span>
              <select
                className={filterControlClass}
                value={filterDraft.hierarchy}
                onChange={(event) => {
                  const hierarchy = event.currentTarget
                    .value as FilterDraft['hierarchy']
                  setFilterDraft((draft) => ({ ...draft, hierarchy }))
                }}
              >
                <option value="all">{t('list.allCategories')}</option>
                <option value="roots">{t('list.rootCategories')}</option>
                <option value="parent">{t('list.directChildren')}</option>
                <option value="subtree">{t('list.subtree')}</option>
              </select>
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
          <div
            className="overflow-x-auto border-y border-border"
            aria-busy={categories.isFetching}
          >
            <table className="w-full border-collapse bg-card text-left text-sm [&_tbody_th]:min-w-40 [&_tbody_th]:font-semibold [&_tbody_tr:last-child_td]:border-b-0 [&_tbody_tr:last-child_th]:border-b-0 [&_td]:border-b [&_td]:border-border [&_td]:p-3 [&_td]:align-middle [&_th]:border-b [&_th]:border-border [&_th]:p-3 [&_th]:align-middle [&_thead_th]:bg-muted [&_thead_th]:text-xs [&_thead_th]:font-semibold [&_thead_th]:whitespace-nowrap [&_thead_th]:text-muted-foreground">
              <caption className="sr-only">
                {search.sortBy === 'createdAt'
                  ? t('list.defaultSort')
                  : t('list.sortedBy', {
                      field:
                        search.sortBy === 'name'
                          ? t('fields.name')
                          : t('fields.updatedAt'),
                      direction: t(
                        `list.${search.sortDirection === 'asc' ? 'ascending' : 'descending'}`,
                      ),
                    })}
              </caption>
              <thead>
                <tr>
                  <th scope="col">
                    <span className="sr-only">{t('image.title')}</span>
                  </th>
                  <th
                    scope="col"
                    aria-sort={
                      search.sortBy === 'name'
                        ? search.sortDirection === 'asc'
                          ? 'ascending'
                          : 'descending'
                        : undefined
                    }
                  >
                    <button
                      className="inline-flex items-center gap-1.5 border-0 bg-transparent p-0 text-left font-[inherit] font-semibold text-inherit focus-visible:rounded-sm focus-visible:outline-3 focus-visible:outline-offset-3 focus-visible:outline-ring/30"
                      type="button"
                      onClick={() => sortByHeader('name')}
                    >
                      {t('fields.name')}
                      {search.sortBy === 'name' ? (
                        search.sortDirection === 'asc' ? (
                          <ArrowUp aria-hidden="true" />
                        ) : (
                          <ArrowDown aria-hidden="true" />
                        )
                      ) : (
                        <ArrowUpDown aria-hidden="true" />
                      )}
                    </button>
                  </th>
                  <th scope="col">{t('fields.parent')}</th>
                  <th scope="col">{t('fields.status')}</th>
                  <th scope="col">{t('fields.visibility')}</th>
                  <th scope="col">{t('list.effective')}</th>
                  <th
                    scope="col"
                    aria-sort={
                      search.sortBy === 'updatedAt'
                        ? search.sortDirection === 'asc'
                          ? 'ascending'
                          : 'descending'
                        : undefined
                    }
                  >
                    <button
                      className="inline-flex items-center gap-1.5 border-0 bg-transparent p-0 text-left font-[inherit] font-semibold text-inherit focus-visible:rounded-sm focus-visible:outline-3 focus-visible:outline-offset-3 focus-visible:outline-ring/30 [&_svg]:size-3.5 [&_svg]:shrink-0 [&_svg]:text-muted-foreground"
                      type="button"
                      onClick={() => sortByHeader('updatedAt')}
                    >
                      {t('fields.updatedAt')}
                      {search.sortBy === 'updatedAt' ? (
                        search.sortDirection === 'asc' ? (
                          <ArrowUp aria-hidden="true" />
                        ) : (
                          <ArrowDown aria-hidden="true" />
                        )
                      ) : (
                        <ArrowUpDown aria-hidden="true" />
                      )}
                    </button>
                  </th>
                  <th scope="col">
                    <span className="sr-only">{t('list.actions')}</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {categories.data.content.map((category) => (
                  <tr key={category.id}>
                    <td>
                      <CategoryImageThumbnail assetId={category.imageAssetId} />
                    </td>
                    <th scope="row">
                      <span className="block">{category.name}</span>
                      <span className="block text-xs font-normal text-muted-foreground">
                        {category.slug}
                      </span>
                    </th>
                    <td>{parentName(category)}</td>
                    <td>
                      <span
                        className={`inline-flex rounded-md bg-muted px-2 py-1 text-xs whitespace-nowrap text-muted-foreground ${category.status === 'ACTIVE' ? 'text-primary' : ''}`}
                      >
                        {t(`values.${category.status}`)}
                      </span>
                    </td>
                    <td>{t(`values.${category.visibility}`)}</td>
                    <td>
                      {category.effectivelyVisible
                        ? t('values.visible')
                        : t('values.hidden')}
                    </td>
                    <td>
                      {new Intl.DateTimeFormat(i18n.language, {
                        dateStyle: 'medium',
                      }).format(new Date(category.updatedAt))}
                    </td>
                    <td>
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
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <nav
            className="flex items-center justify-between gap-3 text-sm text-muted-foreground max-[48rem]:flex-col max-[48rem]:items-start"
            aria-label={t('list.pagination')}
          >
            <span>
              {t('list.pageSummary', {
                page: (search.page ?? 0) + 1,
                pages: categories.data.totalPages,
                total: categories.data.totalElements,
              })}
            </span>
            <div className="flex items-center justify-end gap-3 max-[48rem]:w-full max-[48rem]:justify-between">
              <Button
                variant="secondary"
                disabled={(search.page ?? 0) <= 0 || categories.isFetching}
                onClick={() =>
                  void navigate({
                    search: (previous) => ({
                      ...previous,
                      page: Math.max(0, (previous.page ?? 0) - 1),
                    }),
                  })
                }
              >
                {t('actions.previous')}
              </Button>
              <Button
                variant="secondary"
                disabled={
                  (search.page ?? 0) >= categories.data.totalPages - 1 ||
                  categories.isFetching
                }
                onClick={() =>
                  void navigate({
                    search: (previous) => ({
                      ...previous,
                      page: (previous.page ?? 0) + 1,
                    }),
                  })
                }
              >
                {t('actions.next')}
              </Button>
            </div>
          </nav>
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

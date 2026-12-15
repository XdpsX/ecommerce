import {
  acceptVariantOption,
  useVariantOptionList,
  variantOptionApi,
} from '../api/variantOptions'
import {
  createOptionBody,
  isValidName,
  validVariantCode,
} from '../model/variantOptionDraft'
import {
  validateVariantOptionSearch,
  variantOptionListParams,
  type VariantOptionSearch,
} from '../model/variantOptionSearch'
import { ApiError } from '@/shared/api/client'
import type {
  CreateVariantOption,
  VariantOptionPage,
} from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import {
  DataTable,
  type DataTableColumn,
} from '@/shared/components/tables/DataTable'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { useQueryClient } from '@tanstack/react-query'
import {
  Link,
  useBlocker,
  useNavigate,
  useSearch,
} from '@tanstack/react-router'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

type Summary = NonNullable<
  ReturnType<typeof useVariantOptionList>['data']
>['content'][number]
type Filters = { q: string; status?: 'ACTIVE' | 'INACTIVE' | undefined }
type UncertainCreate = {
  submitted: CreateVariantOption
  page: number
  results?: VariantOptionPage
  reviewed: boolean
}

function initialFilters(search: VariantOptionSearch): Filters {
  return { q: search.q ?? '', status: search.status }
}

export function VariantOptionListPage() {
  const { t, i18n } = useTranslation('variantOptions')
  const navigate = useNavigate({ from: '/variant-options' })
  const search = useSearch({ from: '/variant-options' })
  const params = variantOptionListParams(search)
  const query = useVariantOptionList(params)
  const client = useQueryClient()
  const [filters, setFilters] = useState(() => initialFilters(search))
  const [creating, setCreating] = useState(false)
  const [name, setName] = useState('')
  const [code, setCode] = useState('')
  const [status, setStatus] = useState<'ACTIVE' | 'INACTIVE'>('INACTIVE')
  const [error, setError] = useState('')
  const [uncertainCreate, setUncertainCreate] = useState<UncertainCreate>()
  const [searchingSubmitted, setSearchingSubmitted] = useState(false)
  const [saving, setSaving] = useState(false)
  const createNameRef = useRef<HTMLInputElement>(null)
  const createDialogRef = useRef<HTMLDialogElement>(null)
  const [createDialogElement, setCreateDialogElement] =
    useState<HTMLDialogElement | null>(null)
  const createButtonRef = useRef<HTMLButtonElement>(null)
  const confirmedCreateNavigation = useRef(false)
  const setCreateDialogRef = useCallback((dialog: HTMLDialogElement | null) => {
    createDialogRef.current = dialog
    setCreateDialogElement(dialog)
  }, [])
  const createDirty = Boolean(
    name || code || status !== 'INACTIVE' || uncertainCreate,
  )

  const closeCreate = () => {
    if (saving) return
    if (createDirty && !window.confirm(t('navigation.confirmCreateDiscard')))
      return
    setCreating(false)
    createButtonRef.current?.focus()
  }

  useBlocker({
    shouldBlockFn: () => {
      if (confirmedCreateNavigation.current) {
        confirmedCreateNavigation.current = false

        return false
      }

      return (
        creating &&
        (saving ||
          (createDirty &&
            !window.confirm(t('navigation.confirmCreateDiscard'))))
      )
    },
    enableBeforeUnload: false,
  })

  useEffect(() => {
    if (!creating) return
    const dialog = createDialogRef.current
    if (!dialog) return
    if (!dialog.open) dialog.showModal()

    return () => {
      if (dialog.open) dialog.close()
    }
  }, [creating])

  useEffect(() => {
    if (!creating) return
    const frame = window.requestAnimationFrame(() =>
      createNameRef.current?.focus(),
    )

    return () => window.cancelAnimationFrame(frame)
  }, [createDirty, creating, saving])

  useEffect(() => {
    if (!creating || (!createDirty && !saving)) return

    return registerNavigationGuard(() =>
      saving ||
      (createDirty && !window.confirm(t('navigation.confirmCreateDiscard')))
        ? false
        : true,
    )
  }, [createDirty, creating, saving, t])
  useEffect(() => {
    if (!creating || (!createDirty && !saving)) return
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', warn)

    return () => window.removeEventListener('beforeunload', warn)
  }, [createDirty, creating, saving])

  useEffect(() => {
    const sync = () =>
      setFilters(
        initialFilters(
          validateVariantOptionSearch(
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
        const q = filters.q.trim()

        return {
          ...next,
          ...(q ? { q } : {}),
          ...(filters.status ? { status: filters.status } : {}),
        }
      },
    })
  const clear = () => {
    setFilters({ q: '', status: undefined })
    void navigate({
      search: (previous) => {
        const next = { ...previous, page: 0 }
        delete next.q
        delete next.status

        return next
      },
    })
  }
  const sort = (
    sortBy: VariantOptionSearch['sortBy'],
    sortDirection: 'asc' | 'desc',
  ) =>
    void navigate({
      search: (previous) => ({ ...previous, sortBy, sortDirection, page: 0 }),
    })

  const create = async () => {
    setError('')
    if (uncertainCreate && !uncertainCreate.reviewed) return
    if (!isValidName(name)) return setError(t('errors.invalidName'))
    if (code !== '' && !validVariantCode(code))
      return setError(t('errors.invalidCode'))
    const submitted = createOptionBody({ name, status }, code)
    setUncertainCreate(undefined)
    setSaving(true)
    try {
      const option = await variantOptionApi.create(submitted)
      await acceptVariantOption(client, option)
      toast.success(t('feedback.created'))
      setCreating(false)
      createButtonRef.current?.focus()
      confirmedCreateNavigation.current = true
      void navigate({
        to: '/variant-options/$optionId',
        params: { optionId: option.id },
        search: { ...search },
      }).finally(() => {
        confirmedCreateNavigation.current = false
      })
    } catch (cause) {
      if (
        cause instanceof ApiError &&
        (cause.status === 0 || cause.status >= 500)
      )
        setUncertainCreate({ submitted, page: 0, reviewed: false })
      setError(
        cause instanceof ApiError && cause.code === 'CSRF_INVALID'
          ? t('errors.csrf')
          : cause instanceof ApiError && cause.status === 401
            ? t('errors.sessionExpired')
            : cause instanceof ApiError && cause.status === 403
              ? t('errors.writeForbidden')
              : cause instanceof ApiError &&
                  cause.code === 'VARIANT_OPTION_NAME_CONFLICT'
                ? t('errors.nameConflict')
                : cause instanceof ApiError &&
                    cause.code === 'VARIANT_OPTION_CODE_CONFLICT'
                  ? t('errors.codeConflict')
                  : cause instanceof ApiError &&
                      (cause.status === 0 || cause.status >= 500)
                    ? t('errors.createUncertain')
                    : t('errors.request'),
      )
    } finally {
      setSaving(false)
    }
  }

  const searchSubmitted = async (page = 0) => {
    if (!uncertainCreate || searchingSubmitted) return
    setSearchingSubmitted(true)
    setError('')
    try {
      const results = await variantOptionApi.list({
        page,
        size: 10,
        q: uncertainCreate.submitted.code ?? uncertainCreate.submitted.name,
        sortBy: 'name',
        sortDirection: 'asc',
      })
      setUncertainCreate((current) =>
        current ? { ...current, page, results, reviewed: false } : current,
      )
    } catch {
      setError(t('errors.reconcileCreateFailed'))
    } finally {
      setSearchingSubmitted(false)
    }
  }

  const columns: DataTableColumn<Summary>[] = [
    {
      id: 'name',
      header: t('fields.name'),
      rowHeader: true,
      sortable: true,
      sortDescFirst: false,
      cell: (option) => (
        <Link
          to="/variant-options/$optionId"
          params={{ optionId: option.id }}
          search={{ ...search }}
          className="text-primary underline-offset-4 hover:underline"
        >
          {option.name}
        </Link>
      ),
    },
    {
      id: 'code',
      header: t('fields.code'),
      sortable: true,
      sortDescFirst: false,
      cell: (option) => <code className="break-all">{option.code}</code>,
    },
    {
      id: 'status',
      header: t('fields.status'),
      cell: (option) => t(`values.${option.status}`),
    },
    {
      id: 'updatedAt',
      header: t('fields.updatedAt'),
      sortable: true,
      sortDescFirst: false,
      cell: (option) => (
        <time dateTime={option.updatedAt}>
          {new Date(option.updatedAt).toLocaleString(i18n.language)}
        </time>
      ),
    },
    {
      id: 'createdAt',
      header: t('fields.createdAt'),
      sortable: true,
      sortDescFirst: false,
      cell: (option) => (
        <time dateTime={option.createdAt}>
          {new Date(option.createdAt).toLocaleString(i18n.language)}
        </time>
      ),
    },
  ]
  const errorStatus = query.error instanceof ApiError ? query.error.status : 0
  const hasFilters = Boolean(search.q || search.status)

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="variant-option-list-title"
    >
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="variant-option-list-title"
            className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]"
          >
            {t('list.title')}
          </h1>
          <p className="mt-1.5 text-muted-foreground">
            {t('list.description')}
          </p>
        </div>
        <Button
          ref={createButtonRef}
          onClick={() => {
            setName('')
            setCode('')
            setStatus('INACTIVE')
            setError('')
            setUncertainCreate(undefined)
            setCreating(true)
          }}
        >
          {t('actions.create')}
        </Button>
      </header>
      <section
        className="grid gap-3 border-y border-border py-4"
        aria-label={t('list.filters')}
      >
        <div className="grid grid-cols-[minmax(12rem,1fr)_minmax(9rem,0.45fr)_auto_auto] items-end gap-3 max-[48rem]:grid-cols-2 max-[32rem]:grid-cols-1">
          <label className="grid gap-1.5 text-[0.8125rem] font-medium">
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
          <Button onClick={apply}>{t('list.searchAction')}</Button>
          <Button variant="outline" onClick={clear} disabled={!hasFilters}>
            {t('list.clearFilters')}
          </Button>
        </div>
      </section>
      {query.isLoading ? (
        <div
          className="grid gap-2.5"
          role="status"
          aria-label={t('list.loading')}
        >
          <span className="h-11 animate-pulse rounded-md bg-muted" />
          <span className="h-11 w-[88%] animate-pulse rounded-md bg-muted" />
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
        </div>
      ) : (
        <DataTable
          data={query.data?.content ?? []}
          columns={columns}
          busy={query.isFetching}
          caption={t('list.pageSummary', {
            page: search.page + 1,
            pages: query.data?.totalPages ?? 1,
            total: query.data?.totalElements ?? 0,
          })}
          sorting={{ id: search.sortBy, desc: search.sortDirection === 'desc' }}
          onSortChange={(id, direction) => {
            if (
              id === 'name' ||
              id === 'code' ||
              id === 'updatedAt' ||
              id === 'createdAt'
            )
              sort(id, direction)
          }}
          pagination={{
            pageIndex: search.page,
            pageSize: search.size,
            pageCount: query.data?.totalPages ?? 0,
            onPageChange: (page) =>
              void navigate({ search: (previous) => ({ ...previous, page }) }),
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
      )}
      {creating && (
        <dialog
          ref={setCreateDialogRef}
          className="fixed inset-0 m-auto grid max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-xl overflow-y-auto rounded-xl border border-border bg-card p-0 text-foreground shadow-[var(--shadow-overlay)] backdrop:bg-[var(--modal-backdrop)]"
          aria-labelledby="variant-option-create-title"
          onCancel={(event) => {
            event.preventDefault()
            closeCreate()
          }}
        >
          <section className="grid gap-5 p-6">
            <header>
              <h2
                id="variant-option-create-title"
                className="m-0 text-xl font-semibold"
              >
                {t('create.title')}
              </h2>
              <p className="mt-1 text-sm text-muted-foreground">
                {t('create.description')}
              </p>
            </header>
            <label className="grid gap-1.5 text-sm">
              {t('fields.name')}
              <input
                ref={createNameRef}
                maxLength={400}
                value={name}
                disabled={saving}
                onChange={(event) => {
                  setName(event.currentTarget.value)
                  setUncertainCreate((current) =>
                    current ? { ...current, reviewed: false } : current,
                  )
                }}
                className="min-h-10 rounded-md border border-input bg-card px-3"
              />
            </label>
            <label className="grid gap-1.5 text-sm">
              {t('fields.code')}
              <input
                value={code}
                disabled={saving}
                onChange={(event) => {
                  setCode(event.currentTarget.value)
                  setUncertainCreate((current) =>
                    current ? { ...current, reviewed: false } : current,
                  )
                }}
                placeholder={t('create.codePlaceholder')}
                className="min-h-10 rounded-md border border-input bg-card px-3 font-mono"
              />
            </label>
            <label className="grid gap-1.5 text-sm">
              {t('fields.status')}
              <SelectField
                value={status}
                disabled={saving}
                portalContainer={createDialogElement}
                options={[
                  { value: 'ACTIVE', label: t('values.ACTIVE') },
                  { value: 'INACTIVE', label: t('values.INACTIVE') },
                ]}
                onValueChange={(value) => {
                  setStatus(value as typeof status)
                  setUncertainCreate((current) =>
                    current ? { ...current, reviewed: false } : current,
                  )
                }}
              />
            </label>
            {error && (
              <p role="alert" className="text-sm text-destructive">
                {error}
              </p>
            )}
            {uncertainCreate && (
              <section
                className="grid gap-3 rounded-md border border-amber-700/30 bg-amber-50 p-4 text-sm dark:bg-amber-950/20"
                aria-label={t('recovery.createTitle')}
              >
                <h3 className="m-0 font-semibold">
                  {t('recovery.createTitle')}
                </h3>
                <p className="m-0">
                  {t('recovery.createSubmitted', {
                    name: uncertainCreate.submitted.name,
                    code:
                      uncertainCreate.submitted.code ??
                      t('create.generatedCode'),
                  })}
                </p>
                <p className="m-0">{t('recovery.createCandidatesNotice')}</p>
                {uncertainCreate.results && (
                  <>
                    {uncertainCreate.results.content.length === 0 ? (
                      <p role="status" className="m-0">
                        {t('recovery.createNoCandidates')}
                      </p>
                    ) : (
                      <ul
                        className="m-0 grid list-none gap-1 border-y border-border py-3 pl-0"
                        aria-label={t('recovery.createCandidates')}
                      >
                        {uncertainCreate.results.content.map((candidate) => (
                          <li key={candidate.id} className="break-words">
                            {candidate.name}{' '}
                            <code className="break-all">{candidate.code}</code>
                            {' · '}
                            {t(`values.${candidate.status}`)}
                          </li>
                        ))}
                      </ul>
                    )}
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span>
                        {t('recovery.createPage', {
                          page: uncertainCreate.page + 1,
                          pages: Math.max(
                            1,
                            uncertainCreate.results.totalPages,
                          ),
                        })}
                      </span>
                      <div className="flex gap-2">
                        <Button
                          variant="outline"
                          disabled={
                            searchingSubmitted || uncertainCreate.page <= 0
                          }
                          onClick={() =>
                            void searchSubmitted(uncertainCreate.page - 1)
                          }
                        >
                          {t('actions.previous')}
                        </Button>
                        <Button
                          variant="outline"
                          disabled={
                            searchingSubmitted ||
                            uncertainCreate.page + 1 >=
                              uncertainCreate.results.totalPages
                          }
                          onClick={() =>
                            void searchSubmitted(uncertainCreate.page + 1)
                          }
                        >
                          {t('actions.next')}
                        </Button>
                      </div>
                    </div>
                  </>
                )}
                <Button
                  variant="outline"
                  disabled={saving || searchingSubmitted}
                  onClick={() => void searchSubmitted(0)}
                >
                  {searchingSubmitted
                    ? t('actions.searching')
                    : t('actions.searchSubmitted')}
                </Button>
                <Button
                  variant="outline"
                  disabled={saving || !uncertainCreate.results}
                  aria-pressed={uncertainCreate.reviewed}
                  onClick={() =>
                    setUncertainCreate((current) =>
                      current ? { ...current, reviewed: true } : current,
                    )
                  }
                >
                  {t('actions.reviewedCreateResults')}
                </Button>
              </section>
            )}
            <footer className="flex flex-wrap justify-end gap-2">
              <Button
                variant="outline"
                disabled={saving}
                onClick={() => {
                  closeCreate()
                }}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  saving ||
                  Boolean(uncertainCreate && !uncertainCreate.reviewed)
                }
                onClick={() => void create()}
              >
                {saving
                  ? t('actions.saving')
                  : uncertainCreate
                    ? t('actions.submitNewCreate')
                    : t('actions.create')}
              </Button>
            </footer>
          </section>
        </dialog>
      )}
    </section>
  )
}

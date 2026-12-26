import { skuApi, skuKeys, skuListQuery, skuOptionsQuery } from '../api/sku'
import { formatVnd } from '../model/skuPrice'
import { SkuBatchEditor } from './SkuBatchEditor'
import { SkuEditorPanel } from './SkuEditorPanel'
import { useSession } from '@/features/auth/session'
import { MediaImageThumbnail } from '@/features/media'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { getSessionGeneration } from '@/shared/api/client'
import type { SkuView } from '@/shared/api/generated/model'
import type { ProductOptionsView } from '@/shared/api/generated/model'
import type { SkuBatchResult } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useBlocker } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductVariants({
  shopId,
  productId,
  initialVersion,
}: {
  shopId: string
  productId: string
  initialVersion: number
}) {
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const capabilities = useWorkspaceCapabilities()
  const client = useQueryClient()
  const { t, i18n } = useTranslation('products')
  const canRead = capabilities.data?.productRead ?? false
  const canWrite = capabilities.data?.productWrite ?? false
  const canLookup = capabilities.data?.catalogLookupRead ?? false
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<'ACTIVE' | 'INACTIVE' | ''>(
    '',
  )
  const [optionSearch, setOptionSearch] = useState('')
  const [optionPage, setOptionPage] = useState(0)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [selectedSku, setSelectedSku] = useState<SkuView | null>(null)
  const [editorDirty, setEditorDirty] = useState(false)
  const [optionIds, setOptionIds] = useState<string[] | null>(null)
  const [optionBaselineIds, setOptionBaselineIds] = useState<string[] | null>(
    null,
  )
  const [optionVersion, setOptionVersion] = useState<number | null>(null)
  const [configRecovery, setConfigRecovery] =
    useState<ProductOptionsView | null>(null)
  const [message, setMessage] = useState('')
  const [writeVersion, setWriteVersion] = useState(String(initialVersion))
  const [writeRows, setWriteRows] = useState<SkuView[]>([])
  const listParams = {
    page,
    size: 20,
    ...(search.trim() ? { q: search.trim() } : {}),
    ...(statusFilter ? { status: statusFilter } : {}),
  }
  const optionParams = {
    page: optionPage,
    size: 100,
    ...(optionSearch.trim() ? { q: optionSearch.trim() } : {}),
  }
  const config = useQuery({
    ...skuOptionsQuery(generation, subject, shopId, productId),
    enabled: canRead && Boolean(subject),
  })
  const list = useQuery({
    ...skuListQuery(generation, subject, shopId, productId, listParams),
    enabled: canRead && Boolean(subject),
  })
  const skuPage = list.data
  const refetchSkus = list.refetch
  const lookup = useQuery({
    queryKey: skuKeys.optionLookup(generation, subject, shopId, optionParams),
    queryFn: ({ signal }) => skuApi.optionLookup(shopId, optionParams, signal),
    enabled: canLookup && canWrite && Boolean(subject),
    retry: false,
  })
  const save = useMutation({
    mutationFn: (expectedVersion?: number) =>
      skuApi.saveOptions(shopId, productId, {
        expectedVersion:
          expectedVersion ??
          optionVersion ??
          config.data?.version ??
          initialVersion,
        optionIds: optionIds ?? [],
      }),
    onSuccess: (result) => {
      setMessage(t('sku.configurationSaved'))
      setOptionIds(null)
      setOptionBaselineIds(null)
      setOptionVersion(null)
      setConfigRecovery(null)
      void client.invalidateQueries({
        queryKey: skuKeys.root(generation, subject, shopId, productId),
      })
      void client.invalidateQueries({
        queryKey: ['products', generation, subject, shopId],
      })
      if (result.version === config.data?.version) return
      void client.invalidateQueries({
        queryKey: [
          'products',
          generation,
          subject,
          shopId,
          'detail',
          productId,
        ],
      })
    },
    onError: () => setMessage(t('sku.configurationFailed')),
  })
  const listedSelection = skuPage?.content.find((sku) => sku.id === selectedId)
  const selected =
    listedSelection &&
    (!selectedSku ||
      listedSelection.version > selectedSku.version ||
      (listedSelection.version === selectedSku.version &&
        Date.parse(listedSelection.asOf) > Date.parse(selectedSku.asOf)))
      ? listedSelection
      : selectedSku
  const configured =
    optionIds ?? config.data?.options.map((option) => option.id) ?? []
  const configDirty =
    optionIds !== null &&
    optionIds.join() !==
      (config.data?.options.map((item) => item.id).join() ?? '')
  const askDiscard = () =>
    !configDirty || window.confirm(t('sku.discardConfirm'))
  useBlocker({ shouldBlockFn: () => !askDiscard(), enableBeforeUnload: false })
  const discardEditor = () => {
    if (!editorDirty) return true
    if (!window.confirm(t('sku.discardConfirm'))) return false
    setEditorDirty(false)

    return true
  }
  const selectSku = (id: string) => {
    if (!discardEditor()) return
    const next = selectedId === id ? null : id
    setSelectedId(next)
    setSelectedSku(
      next ? (list.data?.content.find((sku) => sku.id === next) ?? null) : null,
    )
  }
  const changeSkuPage = (next: number) => {
    if (!discardEditor()) return
    setSelectedId(null)
    setSelectedSku(null)
    setPage(next)
  }
  useEffect(() => {
    if (!configDirty) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [configDirty])
  useEffect(() => {
    if (!canRead || !skuPage) return
    const now = Date.now()
    const nextBoundary = skuPage.content
      .flatMap((sku) => [sku.saleStartsAt, sku.saleEndsAt])
      .filter(
        (value): value is string => value !== null && Date.parse(value) > now,
      )
      .map(Date.parse)
      .sort((a, b) => a - b)[0]
    const timer =
      nextBoundary === undefined
        ? undefined
        : window.setTimeout(
            () => {
              void refetchSkus()
              void client.invalidateQueries({
                queryKey: ['products', generation, subject, shopId],
              })
            },
            Math.min(nextBoundary - now, 2_147_000_000),
          )
    const refresh = () => {
      void refetchSkus()
      void client.invalidateQueries({
        queryKey: ['products', generation, subject, shopId],
      })
    }
    window.addEventListener('focus', refresh)

    return () => {
      if (timer !== undefined) window.clearTimeout(timer)
      window.removeEventListener('focus', refresh)
    }
  }, [canRead, client, generation, refetchSkus, shopId, skuPage, subject])

  return (
    <section
      className="grid min-w-0 gap-4"
      aria-labelledby="product-variants-title"
    >
      <header className="grid gap-1">
        <h2 id="product-variants-title" className="m-0 text-xl font-semibold">
          {t('sku.title')}
        </h2>
        <p className="m-0 text-sm text-muted-foreground">
          {t('sku.description')}
        </p>
      </header>
      {canRead && config.isPending && <p role="status">{t('sku.loading')}</p>}
      {canRead && config.isError && (
        <div role="alert" className="grid justify-items-start gap-2">
          <p>{t('sku.loadFailed')}</p>
          <Button variant="outline" onClick={() => void config.refetch()}>
            {t('actions.retry')}
          </Button>
        </div>
      )}
      {canRead && config.data && (
        <div className="grid min-w-0 gap-4 rounded-lg border border-border p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="m-0 text-base font-semibold">
                {t('sku.configuration')}
              </h3>
              <p className="m-0 mt-1 text-xs text-muted-foreground">
                {t('sku.version', { version: config.data.version })}
              </p>
            </div>
            {canWrite && (
              <Button
                variant="outline"
                disabled={
                  save.isPending ||
                  optionIds === null ||
                  optionIds.join() ===
                    config.data.options.map((item) => item.id).join()
                }
                onClick={() => save.mutate()}
              >
                {save.isPending ? t('sku.saving') : t('sku.saveConfiguration')}
              </Button>
            )}
          </div>
          {!canLookup && canWrite && (
            <p className="m-0 text-sm text-muted-foreground">
              {t('sku.lookupUnavailable')}
            </p>
          )}
          {canLookup && canWrite && (
            <>
              <label className="grid gap-1 text-sm">
                {t('sku.searchOptions')}
                <input
                  className="min-h-10 rounded-md border border-border bg-background px-3"
                  value={optionSearch}
                  onChange={(e) => {
                    setOptionSearch(e.target.value)
                    setOptionPage(0)
                  }}
                />
              </label>
              {lookup.isError && (
                <div
                  role="alert"
                  className="flex flex-wrap items-center gap-2 text-sm"
                >
                  <span>{t('sku.lookupFailed')}</span>
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => void lookup.refetch()}
                  >
                    {t('actions.retry')}
                  </Button>
                </div>
              )}
              <div className="grid gap-2 sm:grid-cols-2">
                {lookup.data?.content.map((option) => (
                  <label
                    key={option.id}
                    className="flex min-h-10 items-center gap-2 rounded-md border border-border px-3 text-sm"
                  >
                    <input
                      type="checkbox"
                      checked={configured.includes(option.id)}
                      disabled={save.isPending}
                      onChange={(event) => {
                        setOptionBaselineIds(
                          (ids) =>
                            ids ?? config.data.options.map((item) => item.id),
                        )
                        setOptionVersion(
                          (version) => version ?? config.data.version,
                        )
                        setOptionIds((current) => {
                          const values =
                            current ??
                            config.data.options.map((item) => item.id)

                          return event.target.checked
                            ? [...values, option.id]
                            : values.filter((id) => id !== option.id)
                        })
                      }}
                    />
                    <span>{option.name}</span>
                  </label>
                ))}
              </div>
              {lookup.data && lookup.data.totalPages > 1 && (
                <div className="flex items-center gap-2">
                  <Button
                    variant="outline"
                    disabled={!optionPage}
                    onClick={() => setOptionPage((value) => value - 1)}
                  >
                    {t('actions.previous')}
                  </Button>
                  <span className="text-sm">
                    {t('sku.page', {
                      page: optionPage + 1,
                      pages: lookup.data.totalPages,
                    })}
                  </span>
                  <Button
                    variant="outline"
                    disabled={optionPage + 1 >= lookup.data.totalPages}
                    onClick={() => setOptionPage((value) => value + 1)}
                  >
                    {t('actions.next')}
                  </Button>
                </div>
              )}
            </>
          )}
          {config.data.options.length > 0 && (
            <div className="grid gap-2">
              <p className="m-0 text-sm">{t('sku.currentOptions')}</p>
              {config.data.options.map((item) => (
                <div key={item.id} className="flex items-center gap-2 text-sm">
                  <span>{item.name}</span>
                  <span className="text-xs text-muted-foreground">
                    {t(`sku.status.${item.status}`)}
                  </span>
                  {item.status === 'INACTIVE' && canWrite && (
                    <Button
                      type="button"
                      variant="outline"
                      disabled={save.isPending}
                      onClick={() => {
                        setOptionBaselineIds(
                          (ids) =>
                            ids ??
                            config.data.options.map((option) => option.id),
                        )
                        setOptionVersion(
                          (version) => version ?? config.data.version,
                        )
                        setOptionIds((current) =>
                          (
                            current ??
                            config.data.options.map((option) => option.id)
                          ).filter((id) => id !== item.id),
                        )
                      }}
                    >
                      {t('sku.removeDimension')}
                    </Button>
                  )}
                </div>
              ))}
            </div>
          )}
          {message && (
            <p role={save.isError ? 'alert' : 'status'} className="m-0 text-sm">
              {message}
            </p>
          )}
          {save.isError && canRead && (
            <Button
              type="button"
              variant="outline"
              className="w-fit"
              onClick={() => {
                void (async () => {
                  try {
                    const latest = await skuApi.options(shopId, productId)
                    setConfigRecovery(latest)
                    client.setQueryData(
                      skuKeys.options(generation, subject, shopId, productId),
                      latest,
                    )
                  } catch {
                    setMessage(t('sku.configurationCheckFailed'))
                  }
                })()
              }}
            >
              {t('sku.checkCurrent')}
            </Button>
          )}
          {configRecovery && (
            <div
              className="grid gap-2 rounded-md border border-border p-3 text-sm"
              role="status"
            >
              <p className="m-0">
                {t('sku.configurationCompare', {
                  original: optionBaselineIds?.join(', ') || '—',
                  draft: configured.join(', ') || '—',
                  latest:
                    configRecovery.options.map((item) => item.id).join(', ') ||
                    '—',
                })}
              </p>
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                    const ids = configRecovery.options.map((item) => item.id)
                    setOptionBaselineIds(ids)
                    setOptionIds(ids)
                    setOptionVersion(configRecovery.version)
                    setConfigRecovery(null)
                    setMessage('')
                    save.reset()
                  }}
                >
                  {t('sku.useCurrentConfiguration')}
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  disabled={!configDirty || save.isPending}
                  onClick={() => save.mutate(configRecovery.version)}
                >
                  {t('sku.retryConfiguration')}
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
      {canRead && config.data && canWrite && (
        <SkuBatchEditor
          shopId={shopId}
          productId={productId}
          version={config.data.version}
          options={config.data.options.filter((option) =>
            configured.includes(option.id),
          )}
          onSaved={(result: SkuBatchResult) => {
            void config.refetch()
            void list.refetch()
            setWriteRows(result.content)
          }}
          onRefresh={() => {
            void config.refetch()
            void list.refetch()
          }}
        />
      )}
      {!canRead && canWrite && (
        <div className="grid gap-3 rounded-lg border border-border p-4">
          <p className="m-0 text-sm text-muted-foreground">
            {t('sku.writeOnly')}
          </p>
          <label className="grid max-w-xs gap-1 text-sm">
            {t('sku.expectedVersion')}
            <input
              inputMode="numeric"
              className="min-h-10 rounded-md border border-border bg-background px-3"
              value={writeVersion}
              onChange={(event) => setWriteVersion(event.target.value)}
            />
          </label>
          {/^(0|[1-9][0-9]*)$/.test(writeVersion) && (
            <SkuBatchEditor
              shopId={shopId}
              productId={productId}
              version={Number(writeVersion)}
              options={[]}
              onSaved={(result) => {
                setWriteRows(result.content)
                setWriteVersion(String(result.version))
                setMessage(
                  t('sku.batchSaved', { count: result.content.length }),
                )
              }}
            />
          )}
          {writeRows.map((sku) => (
            <SkuEditorPanel
              key={sku.id}
              shopId={shopId}
              productId={productId}
              sku={sku}
              onCanonicalChange={(saved) => {
                setWriteVersion(String(saved.version))
                setWriteRows((rows) =>
                  rows.map((row) => (row.id === saved.id ? saved : row)),
                )
              }}
            />
          ))}
          {message && <p role="status">{message}</p>}
        </div>
      )}
      {canRead && (
        <div className="grid min-w-0 gap-3">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <h3 className="m-0 text-base font-semibold">{t('sku.history')}</h3>
            <label className="grid gap-1 text-sm">
              {t('sku.search')}
              <input
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={search}
                onChange={(e) => {
                  if (!discardEditor()) return
                  setSelectedId(null)
                  setSelectedSku(null)
                  setSearch(e.target.value)
                  setPage(0)
                }}
              />
            </label>
            <label className="grid gap-1 text-sm">
              {t('sku.statusLabel')}
              <select
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={statusFilter}
                onChange={(event) => {
                  if (!discardEditor()) return
                  setSelectedId(null)
                  setSelectedSku(null)
                  setStatusFilter(
                    event.target.value as '' | 'ACTIVE' | 'INACTIVE',
                  )
                  setPage(0)
                }}
              >
                <option value="">{t('sku.allStatuses')}</option>
                <option value="ACTIVE">{t('sku.status.ACTIVE')}</option>
                <option value="INACTIVE">{t('sku.status.INACTIVE')}</option>
              </select>
            </label>
          </div>
          {list.isPending && <p role="status">{t('sku.loading')}</p>}
          {list.isError && (
            <div role="alert" className="grid justify-items-start gap-2">
              <p>{t('sku.loadFailed')}</p>
              <Button variant="outline" onClick={() => void list.refetch()}>
                {t('actions.retry')}
              </Button>
            </div>
          )}
          {list.data &&
            (list.data.content.length ? (
              <>
                <div className="relative min-w-0 overflow-x-auto rounded-md border border-border">
                  <table className="w-full min-w-[46rem] border-collapse text-left text-sm">
                    <caption className="sr-only">{t('sku.history')}</caption>
                    <thead className="bg-muted">
                      <tr>
                        <th scope="col" className="p-3">
                          {t('sku.code')}
                        </th>
                        <th scope="col" className="p-3">
                          {t('sku.combination')}
                        </th>
                        <th scope="col" className="p-3">
                          {t('sku.statusLabel')}
                        </th>
                        <th scope="col" className="p-3">
                          {t('sku.price')}
                        </th>
                        <th scope="col" className="p-3">
                          {t('sku.updated')}
                        </th>
                      </tr>
                    </thead>
                    <tbody>
                      {list.data.content.map((sku: SkuView) => (
                        <tr key={sku.id} className="border-t border-border">
                          <td className="p-3">
                            <MediaImageThumbnail
                              key={sku.image?.thumbnailUrl ?? 'empty'}
                              image={sku.image}
                              label={t('image.title')}
                              alt={sku.code}
                              unavailable={t('image.unavailable')}
                              loading={t('image.loading')}
                              empty={t('image.empty')}
                            />
                            <button
                              type="button"
                              className="font-medium underline underline-offset-2"
                              onClick={() => selectSku(sku.id)}
                            >
                              {sku.code}
                            </button>
                            <span className="block text-xs text-muted-foreground">
                              {sku.barcode || t('sku.noBarcode')}
                            </span>
                            {(capabilities.data?.inventoryRead ||
                              capabilities.data?.inventoryWrite) && (
                              <Link
                                className="text-sm text-primary underline underline-offset-2"
                                to="/shops/$shopId/inventory/$skuId"
                                params={{ shopId, skuId: sku.id }}
                                search={{
                                  page: 0,
                                  size: 20,
                                  sortBy: 'skuCode',
                                  sortDirection: 'asc',
                                  historyPage: 0,
                                }}
                              >
                                {t('common:navigation.inventory')}
                                <span className="sr-only"> {sku.code}</span>
                              </Link>
                            )}
                          </td>
                          <td className="max-w-sm p-3">
                            {sku.selections
                              .map(
                                (item) =>
                                  `${item.optionName}: ${item.valueName}`,
                              )
                              .join(' · ') || t('sku.simple')}
                            {!sku.compatible && (
                              <span className="mt-1 block text-xs text-muted-foreground">
                                {t('sku.incompatible')}
                              </span>
                            )}
                          </td>
                          <td className="p-3">
                            {t(`sku.status.${sku.status}`)}
                          </td>
                          <td className="p-3 tabular-nums">
                            {formatVnd(sku.effectivePrice, i18n.language) ??
                              t('sku.unpriced')}
                          </td>
                          <td className="p-3">
                            {new Date(sku.updatedAt).toLocaleString(
                              i18n.language,
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <div className="flex items-center gap-2">
                  <Button
                    variant="outline"
                    disabled={page === 0}
                    onClick={() => changeSkuPage(page - 1)}
                  >
                    {t('actions.previous')}
                  </Button>
                  <span className="text-sm">
                    {t('sku.page', {
                      page: page + 1,
                      pages: Math.max(1, list.data.totalPages),
                    })}
                  </span>
                  <Button
                    variant="outline"
                    disabled={page + 1 >= list.data.totalPages}
                    onClick={() => changeSkuPage(page + 1)}
                  >
                    {t('actions.next')}
                  </Button>
                </div>
              </>
            ) : (
              <p className="m-0 text-sm text-muted-foreground">
                {t('sku.empty')}
              </p>
            ))}
          {selected && (
            <SkuEditorPanel
              key={selected.id}
              shopId={shopId}
              productId={productId}
              sku={selected}
              onDirtyChange={setEditorDirty}
              onCanonicalChange={setSelectedSku}
            />
          )}
        </div>
      )}
    </section>
  )
}

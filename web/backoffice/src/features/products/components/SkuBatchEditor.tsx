import { skuApi, skuKeys } from '../api/sku'
import {
  buildSkuMatrix,
  normalizeBarcode,
  normalizeSkuCode,
  skuCombinationKey,
  type SkuDraftItem,
} from '../model/skuDraft'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { getSessionGeneration } from '@/shared/api/client'
import type { ProductOption } from '@/shared/api/generated/model'
import type { SkuBatchResult } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Props = {
  shopId: string
  productId: string
  version: number
  options: ProductOption[]
  onSaved: (result: SkuBatchResult) => void
  onRefresh?: () => void
}

const emptyItem = (): SkuDraftItem => ({
  code: '',
  barcode: '',
  selections: {},
})

export function SkuBatchEditor({
  shopId,
  productId,
  version,
  options,
  onSaved,
  onRefresh,
}: Props) {
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const capabilities = useWorkspaceCapabilities()
  const queryClient = useQueryClient()
  const { t } = useTranslation('products')
  const canWrite = capabilities.data?.productWrite ?? false
  const canLookup = capabilities.data?.catalogLookupRead ?? false
  const canRead = capabilities.data?.productRead ?? false
  const [draft, setDraft] = useState<SkuDraftItem[]>([emptyItem()])
  const [message, setMessage] = useState('')
  const [recovery, setRecovery] = useState<string[]>([])
  const [uncertainItems, setUncertainItems] = useState<SkuDraftItem[] | null>(
    null,
  )
  const [matrixValues, setMatrixValues] = useState<Record<string, string[]>>({})
  const [matrixValueNames, setMatrixValueNames] = useState<
    Record<string, string>
  >({})
  const [matrixPreview, setMatrixPreview] = useState<SkuDraftItem[] | null>(
    null,
  )
  const [matrixSelected, setMatrixSelected] = useState<string[]>([])
  const matrix = buildSkuMatrix(
    Object.fromEntries(
      options.map((option) => [option.id, matrixValues[option.id] ?? []]),
    ),
  )
  const combinationKeys =
    matrixPreview?.map((item) => skuCombinationKey(item.selections)) ?? []
  const existingCombinations = useQuery({
    queryKey: skuKeys.combinations(
      generation,
      subject,
      shopId,
      productId,
      combinationKeys,
    ),
    queryFn: ({ signal }) =>
      skuApi.combinations(shopId, productId, { combinationKeys }, signal),
    enabled:
      canRead && Boolean(subject && matrixPreview && combinationKeys.length),
    retry: false,
  })
  const dirty = draft.some(
    (item) =>
      item.code || item.barcode || Object.values(item.selections).some(Boolean),
  )
  const askDiscard = () => !dirty || window.confirm(t('sku.discardConfirm'))
  useBlocker({ shouldBlockFn: () => !askDiscard(), enableBeforeUnload: false })
  useEffect(() => {
    if (!dirty) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [dirty])
  const mutation = useMutation({
    mutationFn: (items: SkuDraftItem[]) =>
      skuApi.createBatch(shopId, productId, {
        expectedVersion: version,
        items: items.map((item) => ({
          code: normalizeSkuCode(item.code),
          barcode: normalizeBarcode(item.barcode),
          selections: options.map((option) => ({
            optionId: option.id,
            valueId: item.selections[option.id] ?? '',
          })),
        })),
      }),
    onSuccess: (result) => {
      setDraft([emptyItem()])
      setUncertainItems(null)
      setMessage(t('sku.batchSaved', { count: result.content.length }))
      setRecovery([])
      void queryClient.invalidateQueries({
        queryKey: skuKeys.root(generation, subject, shopId, productId),
      })
      onSaved(result)
    },
    onError: () => setMessage(t('sku.saveFailed')),
  })
  const ready =
    canWrite &&
    draft.length <= 100 &&
    draft.every(
      (item) =>
        /^[A-Z0-9][A-Z0-9_-]{0,63}$/.test(normalizeSkuCode(item.code)) &&
        options.every((option) => Boolean(item.selections[option.id])) &&
        Object.values(item.selections).filter(Boolean).length ===
          options.length,
    )

  if (!canWrite) return null

  return (
    <fieldset className="grid min-w-0 gap-4 rounded-lg border border-border p-4">
      <legend className="px-1 text-sm font-semibold">
        {t('sku.createTitle')}
      </legend>
      {!canLookup && options.length > 0 && (
        <p className="m-0 text-sm text-muted-foreground">
          {t('sku.lookupUnavailable')}
        </p>
      )}
      {canLookup && canRead && options.length > 0 && (
        <section
          className="grid gap-3 rounded-md border border-border p-3"
          aria-labelledby="sku-matrix-title"
        >
          <h3 id="sku-matrix-title" className="m-0 text-sm font-semibold">
            {t('sku.matrixTitle')}
          </h3>
          <p className="m-0 text-sm text-muted-foreground">
            {t('sku.matrixScope')}
          </p>
          <div className="grid gap-3 sm:grid-cols-2">
            {options.map((option) => (
              <SkuMatrixValues
                key={option.id}
                shopId={shopId}
                option={option}
                selected={matrixValues[option.id] ?? []}
                onChange={(valueId, name, checked) => {
                  setMatrixValueNames((current) => ({
                    ...current,
                    [valueId]: name,
                  }))
                  setMatrixValues((current) => {
                    const selected = current[option.id] ?? []

                    return {
                      ...current,
                      [option.id]: checked
                        ? [...new Set([...selected, valueId])]
                        : selected.filter((id) => id !== valueId),
                    }
                  })
                }}
              />
            ))}
          </div>
          <p className="m-0 text-sm" role="status">
            {t('sku.matrixCount', { count: matrix.total })}
          </p>
          {matrix.total > 100 && (
            <p role="alert" className="m-0 text-sm text-destructive">
              {t('sku.matrixNarrow')}
            </p>
          )}
          <Button
            type="button"
            variant="outline"
            className="w-fit"
            disabled={!matrix.total || matrix.total > 100 || mutation.isPending}
            onClick={() => {
              setMatrixPreview(
                matrix.combinations.map((selections) => ({
                  code: '',
                  barcode: '',
                  selections,
                })),
              )
              setMatrixSelected([])
            }}
          >
            {t('sku.previewMatrix')}
          </Button>
          {matrixPreview && (
            <div className="grid gap-2">
              {existingCombinations.isPending && (
                <p role="status">{t('sku.matrixChecking')}</p>
              )}
              {existingCombinations.isError && (
                <div role="alert" className="flex flex-wrap items-center gap-2">
                  <span>{t('sku.lookupFailed')}</span>
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => void existingCombinations.refetch()}
                  >
                    {t('actions.retry')}
                  </Button>
                </div>
              )}
              {!existingCombinations.isError &&
                existingCombinations.data &&
                matrixPreview.map((item) => {
                  const key = skuCombinationKey(item.selections)
                  const existing = existingCombinations.data.find(
                    (sku) => sku.combinationKey === key,
                  )
                  const description = options
                    .map(
                      (option) =>
                        `${option.name}: ${matrixValueNames[item.selections[option.id] ?? ''] ?? item.selections[option.id]}`,
                    )
                    .join(' · ')

                  return (
                    <label
                      key={key}
                      className="flex flex-wrap items-center gap-2 rounded border border-border p-2 text-sm"
                    >
                      <input
                        type="checkbox"
                        checked={!existing && matrixSelected.includes(key)}
                        disabled={
                          Boolean(existing) || existingCombinations.isPending
                        }
                        onChange={(event) =>
                          setMatrixSelected((current) =>
                            event.target.checked
                              ? [...current, key]
                              : current.filter(
                                  (candidate) => candidate !== key,
                                ),
                          )
                        }
                      />
                      <span>{description}</span>
                      {existing && (
                        <span className="text-xs text-muted-foreground">
                          {t('sku.matrixExisting', {
                            code: existing.code,
                            status: t(`sku.status.${existing.status}`),
                          })}
                        </span>
                      )}
                    </label>
                  )
                })}
              {existingCombinations.data && (
                <Button
                  type="button"
                  variant="outline"
                  className="w-fit"
                  disabled={mutation.isPending || matrixSelected.length === 0}
                  onClick={() => {
                    const existing = new Set(
                      existingCombinations.data.map(
                        (sku) => sku.combinationKey,
                      ),
                    )
                    const selected = matrixPreview.filter((item) => {
                      const key = skuCombinationKey(item.selections)

                      return matrixSelected.includes(key) && !existing.has(key)
                    })
                    if (!selected.length) return
                    if (dirty && !window.confirm(t('sku.discardConfirm')))
                      return
                    setDraft(selected)
                    setMatrixPreview(null)
                    setMatrixSelected([])
                  }}
                >
                  {t('sku.addMatrixSelection', {
                    count: matrixSelected.length,
                  })}
                </Button>
              )}
            </div>
          )}
        </section>
      )}
      {draft.map((item, index) => (
        <div
          key={index}
          className="grid min-w-0 gap-3 rounded-md border border-border p-3 sm:grid-cols-2"
        >
          <label className="grid gap-1 text-sm">
            {t('sku.code')}
            <input
              disabled={mutation.isPending}
              className="min-h-10 rounded-md border border-border bg-background px-3"
              value={item.code}
              onChange={(event) =>
                setDraft((rows) =>
                  rows.map((row, i) =>
                    i === index ? { ...row, code: event.target.value } : row,
                  ),
                )
              }
            />
          </label>
          <label className="grid gap-1 text-sm">
            {t('sku.barcode')}
            <input
              disabled={mutation.isPending}
              className="min-h-10 rounded-md border border-border bg-background px-3"
              value={item.barcode}
              onChange={(event) =>
                setDraft((rows) =>
                  rows.map((row, i) =>
                    i === index ? { ...row, barcode: event.target.value } : row,
                  ),
                )
              }
            />
          </label>
          {options.map((option) => (
            <SkuValueField
              key={option.id}
              shopId={shopId}
              option={option}
              enabled={canLookup && !mutation.isPending}
              value={item.selections[option.id] ?? ''}
              label={option.name}
              chooseLabel={t('sku.chooseValue')}
              onChange={(value) =>
                setDraft((rows) =>
                  rows.map((row, i) =>
                    i === index
                      ? {
                          ...row,
                          selections: { ...row.selections, [option.id]: value },
                        }
                      : row,
                  ),
                )
              }
            />
          ))}
          {draft.length > 1 && (
            <Button
              type="button"
              variant="outline"
              className="w-fit"
              disabled={mutation.isPending}
              onClick={() =>
                setDraft((rows) => rows.filter((_, i) => i !== index))
              }
            >
              {t('sku.removeRow')}
            </Button>
          )}
        </div>
      ))}
      <div className="flex flex-wrap gap-2">
        <Button
          type="button"
          variant="outline"
          disabled={draft.length >= 100 || mutation.isPending}
          onClick={() => setDraft((rows) => [...rows, emptyItem()])}
        >
          {t('sku.addRow')}
        </Button>
        <Button
          type="button"
          disabled={!ready || mutation.isPending}
          onClick={() => {
            setMessage('')
            setRecovery([])
            const submitted = draft.map((item) => ({
              ...item,
              selections: { ...item.selections },
            }))
            setUncertainItems(submitted)
            mutation.mutate(submitted)
          }}
        >
          {mutation.isPending ? t('sku.saving') : t('sku.create')}
        </Button>
      </div>
      {message && (
        <p role="status" className="m-0 text-sm">
          {message}
        </p>
      )}
      {mutation.isError && (
        <p role="alert" className="m-0 text-sm text-destructive">
          {message}
        </p>
      )}
      {mutation.isError &&
        (capabilities.data?.productRead ? (
          <Button
            type="button"
            variant="outline"
            className="w-fit"
            onClick={() => {
              void (async () => {
                setMessage(t('sku.checkingCurrent'))
                const submitted = uncertainItems ?? draft
                const results = await Promise.allSettled(
                  submitted.map(async (item) => {
                    const code = normalizeSkuCode(item.code)
                    const found = await skuApi.findExactCode(shopId, { code })
                    const row = found[0]
                    if (!row) return t('sku.noCandidate', { code })
                    const expectedKey = skuCombinationKey(item.selections)
                    const matches =
                      row.productId === productId &&
                      row.combinationKey === expectedKey &&
                      row.barcode === normalizeBarcode(item.barcode)

                    return matches
                      ? t('sku.matchCandidate', { code })
                      : t('sku.mismatchCandidate', { code })
                  }),
                )
                const lines = results.map((result, index) =>
                  result.status === 'fulfilled'
                    ? result.value
                    : t('sku.checkFailed', {
                        code: normalizeSkuCode(submitted[index]?.code ?? ''),
                      }),
                )
                setRecovery(lines)
                setMessage(t('sku.recoveryNote'))
              })()
            }}
          >
            {t('sku.checkCurrent')}
          </Button>
        ) : (
          <p className="m-0 text-sm">{t('sku.recoveryNoRead')}</p>
        ))}
      {mutation.isError && onRefresh && (
        <Button
          type="button"
          variant="outline"
          className="w-fit"
          onClick={onRefresh}
        >
          {t('sku.refreshConfiguration')}
        </Button>
      )}
      {recovery.length > 0 && (
        <ul className="m-0 list-disc pl-5 text-sm">
          {recovery.map((line, index) => (
            <li key={`${index}:${line}`}>{line}</li>
          ))}
        </ul>
      )}
    </fieldset>
  )
}

function SkuValueField({
  shopId,
  option,
  enabled,
  value,
  label,
  chooseLabel,
  onChange,
}: {
  shopId: string
  option: ProductOption
  enabled: boolean
  value: string
  label: string
  chooseLabel: string
  onChange: (value: string) => void
}) {
  const { t } = useTranslation('products')
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: skuKeys.valueLookup(generation, subject, shopId, option.id, {
      page,
      size: 100,
    }),
    queryFn: ({ signal }) =>
      skuApi.valueLookup(shopId, option.id, { page, size: 100 }, signal),
    enabled: enabled && Boolean(subject),
    retry: false,
  })

  return (
    <label className="grid gap-1 text-sm">
      {label}
      <select
        className="min-h-10 rounded-md border border-border bg-background px-3"
        disabled={!enabled || query.isPending}
        value={value}
        onChange={(event) => onChange(event.target.value)}
      >
        <option value="">{chooseLabel}</option>
        {value && !query.data?.content.some((item) => item.id === value) && (
          <option value={value}>{value}</option>
        )}
        {query.data?.content.map((item) => (
          <option key={item.id} value={item.id}>
            {item.name}
          </option>
        ))}
      </select>
      {query.data && query.data.totalPages > 1 && (
        <span className="flex items-center gap-2 text-xs">
          <button
            type="button"
            aria-label={t('sku.previousValuesPage')}
            disabled={!page}
            onClick={() => setPage((current) => current - 1)}
          >
            ‹
          </button>
          <span>
            {page + 1} / {query.data.totalPages}
          </span>
          <button
            type="button"
            aria-label={t('sku.nextValuesPage')}
            disabled={page + 1 >= query.data.totalPages}
            onClick={() => setPage((current) => current + 1)}
          >
            ›
          </button>
        </span>
      )}
      {query.isError && (
        <span
          role="alert"
          className="flex items-center gap-2 text-xs text-destructive"
        >
          {t('sku.lookupFailed')}
          <button type="button" onClick={() => void query.refetch()}>
            {t('actions.retry')}
          </button>
        </span>
      )}
    </label>
  )
}

function SkuMatrixValues({
  shopId,
  option,
  selected,
  onChange,
}: {
  shopId: string
  option: ProductOption
  selected: string[]
  onChange: (valueId: string, name: string, checked: boolean) => void
}) {
  const { t } = useTranslation('products')
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: skuKeys.valueLookup(generation, subject, shopId, option.id, {
      page,
      size: 100,
    }),
    queryFn: ({ signal }) =>
      skuApi.valueLookup(shopId, option.id, { page, size: 100 }, signal),
    enabled: Boolean(subject),
    retry: false,
  })

  return (
    <fieldset className="grid gap-2 rounded border border-border p-2">
      <legend className="px-1 text-sm">{option.name}</legend>
      {query.data?.content.map((item) => (
        <label key={item.id} className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={selected.includes(item.id)}
            onChange={(event) =>
              onChange(item.id, item.name, event.target.checked)
            }
          />
          {item.name}
        </label>
      ))}
      {query.isError && (
        <p role="alert" className="m-0 text-xs text-destructive">
          {t('sku.lookupFailed')}
        </p>
      )}
      {query.data && query.data.totalPages > 1 && (
        <div className="flex items-center gap-2 text-xs">
          <Button
            type="button"
            variant="outline"
            disabled={!page}
            onClick={() => setPage((current) => current - 1)}
          >
            {t('actions.previous')}
          </Button>
          <span>
            {page + 1} / {query.data.totalPages}
          </span>
          <Button
            type="button"
            variant="outline"
            disabled={page + 1 >= query.data.totalPages}
            onClick={() => setPage((current) => current + 1)}
          >
            {t('actions.next')}
          </Button>
        </div>
      )}
    </fieldset>
  )
}

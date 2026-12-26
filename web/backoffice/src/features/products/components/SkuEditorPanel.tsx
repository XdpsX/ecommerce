import { galleryQuery } from '../api/gallery'
import { skuApi, skuKeys } from '../api/sku'
import { formatVnd, isSkuAmount, validSaleTuple } from '../model/skuPrice'
import { useSession } from '@/features/auth/session'
import { MediaImageThumbnail } from '@/features/media'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError } from '@/shared/api/client'
import { getSessionGeneration } from '@/shared/api/client'
import type { SkuView } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

export function SkuEditorPanel({
  shopId,
  productId,
  sku,
  onDirtyChange,
  onCanonicalChange,
}: {
  shopId: string
  productId: string
  sku: SkuView
  onDirtyChange?: (dirty: boolean) => void
  onCanonicalChange?: (sku: SkuView) => void
}) {
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const mounted = useRef(true)
  const [checking, setChecking] = useState(false)
  useEffect(() => {
    mounted.current = true

    return () => {
      mounted.current = false
    }
  }, [])
  const active = () => mounted.current && generation === getSessionGeneration()
  const capabilities = useWorkspaceCapabilities()
  const client = useQueryClient()
  const { t, i18n } = useTranslation('products')
  const canWrite = capabilities.data?.productWrite ?? false
  const canRead = capabilities.data?.productRead ?? false
  const [barcode, setBarcode] = useState(sku.barcode ?? '')
  const [status, setStatus] = useState(sku.status)
  const [base, setBase] = useState(sku.basePrice ?? '')
  const [sale, setSale] = useState(sku.salePrice ?? '')
  const [starts, setStarts] = useState(sku.saleStartsAt ?? '')
  const [ends, setEnds] = useState(sku.saleEndsAt ?? '')
  const [imageEntryId, setImageEntryId] = useState(
    sku.imageGalleryEntryId ?? '',
  )
  const [message, setMessage] = useState('')
  const [failedOperation, setFailedOperation] = useState<
    'details' | 'price' | 'image' | null
  >(null)
  const [baseline, setBaseline] = useState(sku)
  const [currentVersion, setCurrentVersion] = useState(sku.version)
  const [latest, setLatest] = useState<SkuView | null>(null)
  const [imageReview, setImageReview] = useState<SkuView | null>(null)
  const gallery = useQuery({
    ...galleryQuery(generation, subject, shopId, productId),
    enabled: canRead && Boolean(subject),
  })
  const imageDirty = imageEntryId !== (baseline.imageGalleryEntryId ?? '')
  const [priceReview, setPriceReview] = useState<{
    original: SkuView
    latest: SkuView
  } | null>(null)
  const [detailsReview, setDetailsReview] = useState<{
    original: SkuView
    latest: SkuView
  } | null>(null)
  const detailsDirty =
    barcode !== (baseline.barcode ?? '') || status !== baseline.status
  const priceDirty =
    base !== (baseline.basePrice ?? '') ||
    sale !== (baseline.salePrice ?? '') ||
    starts !== (baseline.saleStartsAt ?? '') ||
    ends !== (baseline.saleEndsAt ?? '')
  const canReactivate =
    baseline.compatible &&
    baseline.selections.every((selection) => selection.active)
  const dirty =
    imageDirty ||
    barcode !== (baseline.barcode ?? '') ||
    status !== baseline.status ||
    base !== (baseline.basePrice ?? '') ||
    sale !== (baseline.salePrice ?? '') ||
    starts !== (baseline.saleStartsAt ?? '') ||
    ends !== (baseline.saleEndsAt ?? '')
  const askDiscard = () => !dirty || window.confirm(t('sku.discardConfirm'))
  useBlocker({ shouldBlockFn: () => !askDiscard(), enableBeforeUnload: false })
  useEffect(() => {
    onDirtyChange?.(dirty)

    return () => onDirtyChange?.(false)
  }, [dirty, onDirtyChange])
  useEffect(() => {
    if (!dirty) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [dirty])
  const invalidate = () => {
    void client.invalidateQueries({
      queryKey: skuKeys.root(generation, subject, shopId, productId),
    })
    void client.invalidateQueries({
      queryKey: ['products', generation, subject, shopId],
    })
  }
  const priceMutation = useMutation({
    mutationFn: (expectedVersion: number) =>
      skuApi.updatePrice(shopId, productId, sku.id, {
        expectedVersion,
        basePrice: base.trim() || null,
        salePrice: sale.trim() || null,
        saleStartsAt: starts.trim() || null,
        saleEndsAt: ends.trim() || null,
      }),
    onSuccess: (saved) => {
      if (!active()) return
      if (
        imageDirty &&
        saved.imageGalleryEntryId !== baseline.imageGalleryEntryId
      )
        setImageReview(saved)
      if (!imageDirty) setImageEntryId(saved.imageGalleryEntryId ?? '')
      const serverDetailsChanged =
        saved.barcode !== baseline.barcode || saved.status !== baseline.status
      if (detailsDirty && serverDetailsChanged) {
        setDetailsReview({ original: baseline, latest: saved })
      }
      setBaseline(saved)
      setCurrentVersion(saved.version)
      if (!detailsDirty) {
        setBarcode(saved.barcode ?? '')
        setStatus(saved.status)
      }
      setBase(saved.basePrice ?? '')
      setSale(saved.salePrice ?? '')
      setStarts(saved.saleStartsAt ?? '')
      setEnds(saved.saleEndsAt ?? '')
      setPriceReview(null)
      setLatest(null)
      setFailedOperation(null)
      onCanonicalChange?.(saved)
      setMessage(t('sku.saved'))
      invalidate()
    },
    onError: () => {
      if (!active()) return
      setFailedOperation('price')
      setMessage(t('sku.priceInvalidOrConflict'))
    },
  })
  const detailMutation = useMutation({
    mutationFn: (expectedVersion: number) =>
      skuApi.update(shopId, productId, sku.id, {
        expectedVersion,
        barcode: barcode.trim() || null,
        status,
      }),
    onSuccess: (saved) => {
      if (!active()) return
      if (
        imageDirty &&
        saved.imageGalleryEntryId !== baseline.imageGalleryEntryId
      )
        setImageReview(saved)
      if (!imageDirty) setImageEntryId(saved.imageGalleryEntryId ?? '')
      const serverPriceChanged =
        saved.basePrice !== baseline.basePrice ||
        saved.salePrice !== baseline.salePrice ||
        saved.saleStartsAt !== baseline.saleStartsAt ||
        saved.saleEndsAt !== baseline.saleEndsAt
      if (priceDirty && serverPriceChanged) {
        setPriceReview({ original: baseline, latest: saved })
      }
      setBaseline(saved)
      setCurrentVersion(saved.version)
      setBarcode(saved.barcode ?? '')
      setStatus(saved.status)
      if (!priceDirty) {
        setBase(saved.basePrice ?? '')
        setSale(saved.salePrice ?? '')
        setStarts(saved.saleStartsAt ?? '')
        setEnds(saved.saleEndsAt ?? '')
      }
      setLatest(null)
      setDetailsReview(null)
      setFailedOperation(null)
      onCanonicalChange?.(saved)
      setMessage(t('sku.saved'))
      invalidate()
    },
    onError: (error) => {
      if (!active()) return
      if (
        error instanceof ApiError &&
        error.code === 'PRODUCT_LAST_ACTIVE_SKU'
      ) {
        setLatest(null)
        setFailedOperation(null)
        setMessage(t('sku.lastActive'))

        return
      }
      setFailedOperation('details')
      setMessage(t('sku.saveFailed'))
    },
  })
  const tupleValid =
    (base === '' || isSkuAmount(base)) &&
    validSaleTuple(base, sale, starts, ends) &&
    !(status === 'ACTIVE' && base === '')
  const imageMutation = useMutation({
    mutationFn: (expectedVersion: number) =>
      skuApi.updateImage(shopId, productId, sku.id, {
        expectedVersion,
        galleryEntryId: imageEntryId || null,
      }),
    onSuccess: (saved) => {
      if (!active()) return
      if (
        detailsDirty &&
        (saved.barcode !== baseline.barcode || saved.status !== baseline.status)
      )
        setDetailsReview({ original: baseline, latest: saved })
      if (
        priceDirty &&
        (saved.basePrice !== baseline.basePrice ||
          saved.salePrice !== baseline.salePrice ||
          saved.saleStartsAt !== baseline.saleStartsAt ||
          saved.saleEndsAt !== baseline.saleEndsAt)
      )
        setPriceReview({ original: baseline, latest: saved })
      if (!detailsDirty) {
        setBarcode(saved.barcode ?? '')
        setStatus(saved.status)
      }
      if (!priceDirty) {
        setBase(saved.basePrice ?? '')
        setSale(saved.salePrice ?? '')
        setStarts(saved.saleStartsAt ?? '')
        setEnds(saved.saleEndsAt ?? '')
      }
      setImageEntryId(saved.imageGalleryEntryId ?? '')
      setImageReview(null)
      setBaseline(saved)
      setCurrentVersion(saved.version)
      setLatest(null)
      setFailedOperation(null)
      setMessage(t('image.saved'))
      onCanonicalChange?.(saved)
      invalidate()
    },
    onError: () => {
      if (!active()) return
      setFailedOperation('image')
      setMessage(t('image.failed'))
    },
  })
  const busy =
    checking ||
    detailMutation.isPending ||
    priceMutation.isPending ||
    imageMutation.isPending
  const failed = failedOperation !== null
  const timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone

  return (
    <section
      className="grid min-w-0 gap-4 rounded-lg border border-border p-4"
      aria-labelledby="sku-editor-title"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 id="sku-editor-title" className="m-0 text-base font-semibold">
            {t('sku.editTitle', { code: sku.code })}
          </h3>
          <p className="m-0 mt-1 text-xs text-muted-foreground">
            {t('sku.version', { version: currentVersion })} ·{' '}
            {sku.compatible ? t('sku.compatible') : t('sku.incompatible')}
          </p>
        </div>
        <span className="rounded-sm bg-muted px-2 py-1 text-xs">
          {t(`sku.status.${sku.status}`)}
        </span>
      </div>
      <dl className="grid gap-2 text-sm sm:grid-cols-2">
        <div>
          <dt className="text-xs text-muted-foreground">
            {t('sku.combination')}
          </dt>
          <dd className="m-0 break-words">
            {sku.selections
              .map(
                (selection) =>
                  `${selection.optionName}: ${selection.valueName}`,
              )
              .join(' · ') || t('sku.simple')}
          </dd>
        </div>
        <div>
          <dt className="text-xs text-muted-foreground">{t('sku.created')}</dt>
          <dd className="m-0">
            {new Date(sku.createdAt).toLocaleString(i18n.language)} ·{' '}
            {sku.createdBy}
          </dd>
        </div>
      </dl>
      <div className="flex items-center gap-3">
        <MediaImageThumbnail
          key={sku.image?.thumbnailUrl ?? 'empty'}
          image={sku.image}
          label={t('image.title')}
          alt={sku.code}
          unavailable={t('image.unavailable')}
          loading={t('image.loading')}
          empty={t('image.empty')}
        />
        <span className="text-sm text-muted-foreground">
          {sku.imageGalleryEntryId ? t('image.explicit') : t('image.fallback')}
        </span>
      </div>
      {canWrite ? (
        <fieldset className="contents" disabled={busy}>
          <div className="grid gap-3 rounded-md border border-border p-3">
            <label className="grid gap-1 text-sm">
              {t('image.title')}
              <select
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={imageEntryId}
                disabled={!canRead || gallery.isPending || gallery.isError}
                onChange={(event) => setImageEntryId(event.target.value)}
              >
                <option value="">{t('image.fallback')}</option>
                {imageEntryId &&
                  !gallery.data?.entries.some(
                    (entry) => entry.id === imageEntryId,
                  ) && (
                    <option value={imageEntryId}>{t('image.retained')}</option>
                  )}
                {canRead &&
                  gallery.data?.entries.map((entry) => (
                    <option key={entry.id} value={entry.id}>
                      {t('image.entry', { position: entry.position + 1 })}
                    </option>
                  ))}
              </select>
            </label>
            {canRead && (
              <div className="flex flex-wrap gap-2">
                {gallery.data?.entries.map((entry) => (
                  <Button
                    type="button"
                    variant="outline"
                    key={entry.id}
                    aria-label={t('image.choose', {
                      position: entry.position + 1,
                    })}
                    aria-pressed={imageEntryId === entry.id}
                    onClick={() => setImageEntryId(entry.id)}
                  >
                    <MediaImageThumbnail
                      image={entry.image}
                      label={t('image.entry', { position: entry.position + 1 })}
                      alt={t('image.entry', { position: entry.position + 1 })}
                      unavailable={t('image.unavailable')}
                      loading={t('image.loading')}
                      empty={t('image.empty')}
                    />
                  </Button>
                ))}
              </div>
            )}
            {gallery.isError && canRead && (
              <p role="alert" className="m-0 text-sm">
                {t('image.loadFailed')}
              </p>
            )}
            {!canRead && (
              <p className="m-0 text-sm text-muted-foreground">
                {t('image.noRead')}
              </p>
            )}
            <div className="flex flex-wrap gap-2">
              <Button
                type="button"
                className="w-fit"
                disabled={imageReview !== null}
                onClick={() => imageMutation.mutate(currentVersion)}
              >
                {t('image.save')}
              </Button>
              {imageEntryId && (
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setImageEntryId('')}
                >
                  {t('image.clear')}
                </Button>
              )}
            </div>
            {imageReview && (
              <div
                role="alert"
                className="grid justify-items-start gap-2 text-sm"
              >
                <p className="m-0">{t('image.review')}</p>
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                    setImageEntryId(imageReview.imageGalleryEntryId ?? '')
                    setImageReview(null)
                  }}
                >
                  {t('image.useCurrent')}
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setImageReview(null)}
                >
                  {t('image.keepDraft')}
                </Button>
              </div>
            )}
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="grid gap-1 text-sm">
              {t('sku.barcode')}
              <input
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={barcode}
                onChange={(e) => setBarcode(e.target.value)}
              />
            </label>
            <label className="grid gap-1 text-sm">
              {t('sku.statusLabel')}
              <select
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={status}
                onChange={(e) => setStatus(e.target.value as SkuView['status'])}
              >
                <option value="INACTIVE">{t('sku.status.INACTIVE')}</option>
                <option value="ACTIVE">{t('sku.status.ACTIVE')}</option>
              </select>
            </label>
          </div>
          <Button
            className="w-fit"
            disabled={
              detailMutation.isPending ||
              detailsReview !== null ||
              (status === 'ACTIVE' &&
                baseline.status !== 'ACTIVE' &&
                (!base || !canReactivate))
            }
            onClick={() => detailMutation.mutate(currentVersion)}
          >
            {detailMutation.isPending ? t('sku.saving') : t('sku.saveDetails')}
          </Button>
          {detailsReview && (
            <div
              className="grid gap-2 rounded-md border border-destructive p-3 text-sm"
              role="alert"
            >
              <p className="m-0">
                {t('sku.detailsComparison', {
                  original: `${detailsReview.original.status} / ${detailsReview.original.barcode ?? '—'}`,
                  draft: `${status} / ${barcode || '—'}`,
                  latest: `${detailsReview.latest.status} / ${detailsReview.latest.barcode ?? '—'}`,
                })}
              </p>
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                    setStatus(detailsReview.latest.status)
                    setBarcode(detailsReview.latest.barcode ?? '')
                    setDetailsReview(null)
                  }}
                >
                  {t('sku.useCurrentDetails')}
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setDetailsReview(null)}
                >
                  {t('sku.keepDetailsDraft')}
                </Button>
              </div>
            </div>
          )}
          {!tupleValid && (
            <p role="alert" className="m-0 text-sm text-destructive">
              {t('sku.priceTupleInvalid')}
            </p>
          )}
          <div className="grid gap-3 rounded-md border border-border p-3">
            <h4 className="m-0 text-sm font-semibold">{t('sku.pricing')}</h4>
            <label className="grid gap-1 text-sm">
              {t('sku.basePrice')}
              <input
                inputMode="numeric"
                className="min-h-10 rounded-md border border-border bg-background px-3"
                value={base}
                onChange={(e) => setBase(e.target.value)}
              />
            </label>
            <p className="m-0 text-xs text-muted-foreground">
              {t('sku.timeZone', { zone: timeZone })}
            </p>
            <div className="grid gap-3 sm:grid-cols-3">
              <label className="grid gap-1 text-sm">
                {t('sku.salePrice')}
                <input
                  inputMode="numeric"
                  className="min-h-10 rounded-md border border-border bg-background px-3"
                  value={sale}
                  onChange={(e) => setSale(e.target.value)}
                />
              </label>
              <label className="grid gap-1 text-sm">
                {t('sku.saleStarts')}
                <input
                  type="text"
                  placeholder="2026-12-25T10:00:00+07:00"
                  className="min-h-10 rounded-md border border-border bg-background px-3"
                  value={starts}
                  onChange={(e) => setStarts(e.target.value)}
                />
              </label>
              <label className="grid gap-1 text-sm">
                {t('sku.saleEnds')}
                <input
                  type="text"
                  placeholder="2026-12-31T23:59:59+07:00"
                  className="min-h-10 rounded-md border border-border bg-background px-3"
                  value={ends}
                  onChange={(e) => setEnds(e.target.value)}
                />
              </label>
            </div>
            {sale && (
              <Button
                type="button"
                variant="outline"
                className="w-fit"
                onClick={() => {
                  setSale('')
                  setStarts('')
                  setEnds('')
                }}
              >
                {t('sku.removeSale')}
              </Button>
            )}
            <Button
              className="w-fit"
              disabled={
                !tupleValid || priceMutation.isPending || priceReview !== null
              }
              onClick={() => priceMutation.mutate(currentVersion)}
            >
              {priceMutation.isPending ? t('sku.saving') : t('sku.savePrice')}
            </Button>
            <p className="m-0 text-xs text-muted-foreground">
              {t('sku.effectivePrice', {
                price:
                  formatVnd(sku.effectivePrice, i18n.language) ??
                  t('sku.unpriced'),
                state: t(`sku.saleState.${sku.saleState}`),
                asOf: new Date(sku.asOf).toLocaleString(i18n.language),
              })}
            </p>
          </div>
          {priceReview && (
            <div
              className="grid gap-2 rounded-md border border-destructive p-3 text-sm"
              role="alert"
            >
              <p className="m-0">
                {t('sku.priceComparison', {
                  original: [
                    priceReview.original.basePrice ?? '—',
                    priceReview.original.salePrice ?? '—',
                    priceReview.original.saleStartsAt ?? '—',
                    priceReview.original.saleEndsAt ?? '—',
                  ].join(' / '),
                  draft: [
                    base || '—',
                    sale || '—',
                    starts || '—',
                    ends || '—',
                  ].join(' / '),
                  latest: [
                    priceReview.latest.basePrice ?? '—',
                    priceReview.latest.salePrice ?? '—',
                    priceReview.latest.saleStartsAt ?? '—',
                    priceReview.latest.saleEndsAt ?? '—',
                  ].join(' / '),
                })}
              </p>
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                    setBase(priceReview.latest.basePrice ?? '')
                    setSale(priceReview.latest.salePrice ?? '')
                    setStarts(priceReview.latest.saleStartsAt ?? '')
                    setEnds(priceReview.latest.saleEndsAt ?? '')
                    setPriceReview(null)
                  }}
                >
                  {t('sku.useCurrentPrice')}
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setPriceReview(null)}
                >
                  {t('sku.keepPriceDraft')}
                </Button>
              </div>
            </div>
          )}
        </fieldset>
      ) : (
        <p className="m-0 text-sm text-muted-foreground">{t('sku.readOnly')}</p>
      )}
      {message && (
        <p role={failed ? 'alert' : 'status'} className="m-0 text-sm">
          {message}
        </p>
      )}
      {failed && canRead && (
        <Button
          type="button"
          variant="outline"
          className="w-fit"
          disabled={busy}
          onClick={() => {
            setChecking(true)
            setLatest(null)
            void (async () => {
              try {
                const result = await skuApi.get(shopId, productId, sku.id)
                if (!active()) return
                setLatest(result)
                setMessage(t('sku.currentLoaded'))
              } catch (error) {
                if (!active()) return
                setMessage(
                  error instanceof ApiError && error.status === 403
                    ? t('sku.recoveryForbidden')
                    : t('sku.reconcileFailed'),
                )
              } finally {
                if (active()) setChecking(false)
              }
            })()
          }}
        >
          {t('sku.checkCurrent')}
        </Button>
      )}
      {latest && (
        <div
          className="grid gap-2 rounded-md border border-border p-3 text-sm"
          role="status"
        >
          <p className="m-0">
            {t('sku.latestVersion', { version: latest.version })} ·{' '}
            {t('sku.comparison', {
              original: baseline.status + ' / ' + baseline.barcode,
              draft: status + ' / ' + barcode,
              latest: latest.status + ' / ' + latest.barcode,
            })}
          </p>
          {priceMutation.isError && (
            <p className="m-0">
              {t('sku.priceComparison', {
                original: [
                  baseline.basePrice ?? '—',
                  baseline.salePrice ?? '—',
                  baseline.saleStartsAt ?? '—',
                  baseline.saleEndsAt ?? '—',
                ].join(' / '),
                draft: [
                  base || '—',
                  sale || '—',
                  starts || '—',
                  ends || '—',
                ].join(' / '),
                latest: [
                  latest.basePrice ?? '—',
                  latest.salePrice ?? '—',
                  latest.saleStartsAt ?? '—',
                  latest.saleEndsAt ?? '—',
                ].join(' / '),
              })}
            </p>
          )}
          {failedOperation === 'image' && (
            <p className="m-0">
              {t('image.comparison', {
                original: baseline.imageGalleryEntryId ?? t('image.fallback'),
                draft: imageEntryId || t('image.fallback'),
                current: latest.imageGalleryEntryId ?? t('image.fallback'),
              })}
            </p>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              variant="outline"
              disabled={busy}
              onClick={() => {
                setBaseline(latest)
                setCurrentVersion(latest.version)
                setBarcode(latest.barcode ?? '')
                setStatus(latest.status)
                setBase(latest.basePrice ?? '')
                setSale(latest.salePrice ?? '')
                setStarts(latest.saleStartsAt ?? '')
                setEnds(latest.saleEndsAt ?? '')
                setImageEntryId(latest.imageGalleryEntryId ?? '')
                setImageReview(null)
                setPriceReview(null)
                setDetailsReview(null)
                setLatest(null)
                onCanonicalChange?.(latest)
                detailMutation.reset()
                priceMutation.reset()
                imageMutation.reset()
                setFailedOperation(null)
                setMessage('')
              }}
            >
              {t('sku.useLatest')}
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={!dirty || busy}
              onClick={() => {
                if (window.confirm(t('sku.retryConfirm'))) {
                  if (failedOperation === 'details')
                    detailMutation.mutate(latest.version)
                  else if (failedOperation === 'image')
                    imageMutation.mutate(latest.version)
                  else priceMutation.mutate(latest.version)
                }
              }}
            >
              {t('sku.retryReviewed')}
            </Button>
          </div>
        </div>
      )}
    </section>
  )
}

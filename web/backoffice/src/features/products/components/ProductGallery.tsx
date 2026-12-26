import { galleryApi, galleryKey, galleryQuery } from '../api/gallery'
import type { GalleryDraft, GallerySlot } from '../model/productGalleryDraft'
import {
  galleryBody,
  galleryChanged,
  galleryDraft,
  galleryMatches,
  moveGallerySlot,
  queuedGallerySlots,
} from '../model/productGalleryDraft'
import { ProductGalleryUploadSlot } from './ProductGalleryUploadSlot'
import { useSession } from '@/features/auth/session'
import { MediaImageThumbnail } from '@/features/media'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import type {
  ProductGalleryRequest,
  ProductGalleryView,
  PublicMediaImage,
} from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductGallery({
  shopId,
  productId,
}: {
  shopId: string
  productId: string
}) {
  const { subject } = useSession()
  const generation = getSessionGeneration()

  return (
    <GalleryEditor
      key={`${generation}:${subject}:${shopId}:${productId}`}
      {...{ shopId, productId, subject, generation }}
    />
  )
}

function GalleryEditor({
  shopId,
  productId,
  subject,
  generation,
}: {
  shopId: string
  productId: string
  subject: string | undefined
  generation: number
}) {
  const { t } = useTranslation('products')
  const capabilities = useWorkspaceCapabilities()
  const canRead = capabilities.data?.productRead ?? false
  const canWrite = capabilities.data?.productWrite ?? false
  const canUpload = Boolean(
    capabilities.data?.shopMediaRead && capabilities.data?.shopMediaUpload,
  )
  const client = useQueryClient()
  const key = galleryKey(generation, subject, shopId, productId)
  const query = useQuery({
    ...galleryQuery(generation, subject, shopId, productId),
    enabled: canRead && Boolean(subject),
  })
  const [draft, setDraft] = useState<GalleryDraft | null>(null)
  const [recovery, setRecovery] = useState<{
    body: ProductGalleryRequest
    current?: ProductGalleryView
  } | null>(null)
  const [checking, setChecking] = useState(false)
  const [message, setMessage] = useState('')
  const alive = useRef(true)
  const readAllowed = useRef(canRead)
  const input = useRef<HTMLInputElement>(null)
  const replaceKey = useRef<string | null>(null)
  useEffect(() => {
    readAllowed.current = canRead
  }, [canRead])
  useEffect(() => {
    alive.current = true

    return () => {
      alive.current = false
    }
  }, [])
  const activeContext = () =>
    alive.current && getSessionGeneration() === generation
  const currentDraft = draft ?? (query.data ? galleryDraft(query.data) : null)
  const dirty = Boolean(draft && galleryChanged(draft))
  const guarded = dirty || Boolean(recovery)
  useBlocker({
    shouldBlockFn: () =>
      guarded && !window.confirm(t('gallery.discardConfirm')),
    enableBeforeUnload: false,
  })
  useEffect(() => {
    if (!guarded) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [guarded])

  const refreshRelated = () => {
    void client.invalidateQueries({
      queryKey: ['products', generation, subject, shopId],
    })
  }
  const checkCurrent = async (body = recovery?.body) => {
    if (!body || !readAllowed.current || !activeContext()) return
    setChecking(true)
    try {
      const current = await galleryApi.get(shopId, productId)
      if (!activeContext() || !readAllowed.current) return
      setRecovery({ body, current })
      setMessage(
        galleryMatches(body, current)
          ? t('gallery.matchingOutcome')
          : t('gallery.compare'),
      )
    } catch {
      if (activeContext()) setMessage(t('gallery.reconcileFailed'))
    } finally {
      if (activeContext()) setChecking(false)
    }
  }
  const save = useMutation({
    mutationFn: (body: ProductGalleryRequest) =>
      galleryApi.update(shopId, productId, body),
    onSuccess: (result) => {
      if (!activeContext() || !readAllowed.current) return
      client.setQueryData(key, result)
      setDraft(null)
      setRecovery(null)
      setMessage(t('gallery.saved', { count: result.clearedSkuImageCount }))
      refreshRelated()
    },
    onError: (error, body) => {
      if (!activeContext()) return
      if (
        error instanceof ApiError &&
        error.status >= 400 &&
        error.status < 500 &&
        error.status !== 409
      ) {
        setMessage(t('gallery.saveFailed'))

        return
      }
      setRecovery({ body })
      setMessage(
        t(
          error instanceof ApiError && error.status === 409
            ? 'gallery.conflict'
            : 'gallery.uncertain',
        ),
      )
      void checkCurrent(body)
    },
  })
  const locked = save.isPending || checking || Boolean(recovery) || !canWrite
  const queued = queuedGallerySlots(currentDraft?.entries ?? [])
  const edit = (change: (value: GalleryDraft) => GalleryDraft) => {
    if (locked || !currentDraft) return
    setDraft(change(currentDraft))
    setMessage('')
  }
  const updateSlot = (slotKey: string, change: Partial<GallerySlot>) => {
    if (!activeContext()) return
    setDraft((value) =>
      value
        ? {
            ...value,
            entries: value.entries.map((slot) =>
              slot.key === slotKey ? { ...slot, ...change } : slot,
            ),
          }
        : value,
    )
  }
  const choose = (slot?: GallerySlot) => {
    if (!canUpload || locked) return
    if (
      slot &&
      slot.skuReferenceCount &&
      !window.confirm(
        t('gallery.replaceConfirm', { count: slot.skuReferenceCount }),
      )
    )
      return
    replaceKey.current = slot?.key ?? null
    if (input.current) input.current.multiple = !slot
    input.current?.click()
  }
  const addFiles = (files: File[]) => {
    if (!canUpload || locked || !currentDraft) return
    const replacing = replaceKey.current
    replaceKey.current = null
    if (
      (replacing && files.length !== 1) ||
      (!replacing && files.length + currentDraft.entries.length > 10)
    ) {
      setMessage(t('gallery.limit'))

      return
    }
    const slots = files.map((file) => {
      const previous = currentDraft.entries.find(
        (slot) => slot.key === replacing,
      )

      return {
        key: crypto.randomUUID(),
        id: previous?.id ?? null,
        mediaId: null,
        image: null,
        skuReferenceCount: previous?.skuReferenceCount ?? 0,
        file,
        state: 'queued',
        attempt: 0,
        resume: false,
      } satisfies GallerySlot
    })
    edit((value) => ({
      ...value,
      entries: replacing
        ? value.entries.flatMap((slot) =>
            slot.key === replacing ? slots : [slot],
          )
        : [...value.entries, ...slots],
    }))
  }
  const remove = (slot: GallerySlot) => {
    if (
      slot.skuReferenceCount &&
      !window.confirm(
        t('gallery.removeConfirm', { count: slot.skuReferenceCount }),
      )
    )
      return
    edit((value) => ({
      ...value,
      entries: value.entries.filter((item) => item.key !== slot.key),
      clearSkuImageEntryIds:
        slot.id && slot.skuReferenceCount
          ? [...new Set([...value.clearSkuImageEntryIds, slot.id])]
          : value.clearSkuImageEntryIds,
    }))
  }
  const thumbnail = (image: PublicMediaImage | null, label: string) => (
    <MediaImageThumbnail
      key={image?.id ?? label}
      image={image}
      label={label}
      alt={label}
      unavailable={t('gallery.imageUnavailable')}
      loading={t('gallery.loading')}
      empty={t('gallery.noImage')}
    />
  )

  return (
    <section
      className="grid gap-4 border-t border-border pt-6"
      aria-labelledby="product-gallery-heading"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 id="product-gallery-heading" className="text-lg font-semibold">
            {t('gallery.title')}
          </h2>
          <p className="text-sm text-muted-foreground">
            {t('gallery.description')}
          </p>
        </div>
        {currentDraft && (
          <span className="text-sm tabular-nums">
            {t('gallery.count', { count: currentDraft.entries.length })}
          </span>
        )}
      </div>
      {!canRead ? (
        <p className="text-sm text-muted-foreground">{t('gallery.noRead')}</p>
      ) : query.isPending ? (
        <p role="status">{t('gallery.loading')}</p>
      ) : query.isError && !currentDraft ? (
        <div>
          <p role="alert">{t('gallery.loadFailed')}</p>
          <Button variant="outline" onClick={() => void query.refetch()}>
            {t('gallery.retry')}
          </Button>
        </div>
      ) : null}
      {currentDraft && canRead && (
        <>
          {!canWrite && (
            <p className="text-sm text-muted-foreground">
              {t('gallery.readOnly')}
            </p>
          )}
          <ol className="grid gap-3">
            {currentDraft.entries.map((slot, index) => (
              <li
                key={slot.key}
                className="flex flex-wrap items-start gap-3 border-b border-border pb-3"
              >
                {thumbnail(
                  slot.image,
                  t('gallery.imageLabel', { position: index + 1 }),
                )}
                <div className="min-w-0 flex-1 space-y-2">
                  <p className="text-sm font-medium">
                    {index === 0
                      ? t('gallery.cover')
                      : t('gallery.imageLabel', { position: index + 1 })}
                    <span className="ml-3 font-normal text-muted-foreground">
                      {t('gallery.references', {
                        count: slot.skuReferenceCount,
                      })}
                    </span>
                  </p>
                  {slot.file ? (
                    <ProductGalleryUploadSlot
                      {...{ shopId, slot }}
                      enabled={
                        canUpload &&
                        canWrite &&
                        (queued.includes(slot.key) ||
                          slot.state === 'uploading')
                      }
                      disabled={locked}
                      onStarted={() =>
                        updateSlot(slot.key, { state: 'uploading' })
                      }
                      onReady={(mediaId, image) =>
                        updateSlot(slot.key, {
                          mediaId,
                          image,
                          state: 'ready',
                          file: undefined,
                        })
                      }
                      onFailed={() => updateSlot(slot.key, { state: 'failed' })}
                      onQueue={(resume) =>
                        updateSlot(slot.key, {
                          state: 'queued',
                          attempt: slot.attempt + 1,
                          resume,
                        })
                      }
                      onDiscard={() => {
                        if (!window.confirm(t('gallery.discardSlotConfirm')))
                          return
                        const original = galleryDraft(
                          currentDraft.original,
                        ).entries.find((entry) => entry.id === slot.id)
                        if (!original) remove(slot)
                        else
                          edit((value) => ({
                            ...value,
                            entries: value.entries.map((entry) =>
                              entry.key === slot.key ? original : entry,
                            ),
                          }))
                      }}
                    />
                  ) : (
                    <p className="text-sm text-muted-foreground">
                      {t('gallery.ready')}
                    </p>
                  )}
                  {canWrite && (
                    <div className="flex flex-wrap gap-2">
                      <Button
                        variant="outline"
                        size="sm"
                        disabled={locked || index === 0}
                        aria-label={t('gallery.earlierLabel', {
                          position: index + 1,
                        })}
                        onClick={() =>
                          edit((value) => ({
                            ...value,
                            entries: moveGallerySlot(value.entries, index, -1),
                          }))
                        }
                      >
                        {t('gallery.earlier')}
                      </Button>
                      <Button
                        variant="outline"
                        size="sm"
                        disabled={
                          locked || index === currentDraft.entries.length - 1
                        }
                        aria-label={t('gallery.laterLabel', {
                          position: index + 1,
                        })}
                        onClick={() =>
                          edit((value) => ({
                            ...value,
                            entries: moveGallerySlot(value.entries, index, 1),
                          }))
                        }
                      >
                        {t('gallery.later')}
                      </Button>
                      {!slot.file && canUpload && (
                        <Button
                          variant="outline"
                          size="sm"
                          disabled={locked}
                          aria-label={t('gallery.replaceLabel', {
                            position: index + 1,
                          })}
                          onClick={() => choose(slot)}
                        >
                          {t('gallery.replace')}
                        </Button>
                      )}
                      {!slot.file && (
                        <Button
                          variant="outline"
                          size="sm"
                          disabled={locked}
                          aria-label={t('gallery.removeLabel', {
                            position: index + 1,
                          })}
                          onClick={() => remove(slot)}
                        >
                          {t('gallery.remove')}
                        </Button>
                      )}
                    </div>
                  )}
                </div>
              </li>
            ))}
          </ol>
          {currentDraft.entries.length === 0 && (
            <p className="text-sm text-muted-foreground">
              {t('gallery.empty')}
            </p>
          )}
          {canWrite && (
            <div className="flex flex-wrap gap-2">
              <input
                ref={input}
                type="file"
                accept="image/jpeg,image/png"
                className="sr-only"
                aria-label={t('gallery.chooseFiles')}
                onChange={(event) => {
                  addFiles(Array.from(event.target.files ?? []))
                  event.target.value = ''
                }}
                disabled={locked || !canUpload}
              />
              <Button
                variant="outline"
                disabled={
                  locked || !canUpload || currentDraft.entries.length >= 10
                }
                onClick={() => choose()}
              >
                {t('gallery.add')}
              </Button>
              <Button
                disabled={
                  locked ||
                  !dirty ||
                  currentDraft.entries.some((slot) => slot.state !== 'ready')
                }
                onClick={() => save.mutate(galleryBody(currentDraft))}
              >
                {save.isPending ? t('gallery.saving') : t('gallery.save')}
              </Button>
              <Button
                variant="outline"
                disabled={locked || !dirty}
                onClick={() => {
                  if (window.confirm(t('gallery.discardConfirm'))) {
                    setDraft(null)
                    setMessage('')
                  }
                }}
              >
                {t('gallery.discard')}
              </Button>
            </div>
          )}
          {canWrite && !canUpload && (
            <p className="text-sm text-muted-foreground">
              {t('gallery.noMedia')}
            </p>
          )}
          {currentDraft.entries.some((slot) => slot.state !== 'ready') && (
            <p className="text-sm text-muted-foreground">
              {t('gallery.unresolved')}
            </p>
          )}
        </>
      )}
      {recovery && (
        <div
          className="grid gap-3 rounded-md border border-border p-4"
          role="region"
          aria-label={t('gallery.recovery')}
        >
          <h3 className="font-semibold">{t('gallery.recovery')}</h3>
          <p className="text-sm">{t('gallery.recoveryHelp')}</p>
          {recovery.current && currentDraft && (
            <div className="grid gap-4 sm:grid-cols-3">
              {[
                {
                  label: t('gallery.original'),
                  images: currentDraft.original.entries.map(
                    (entry) => entry.image,
                  ),
                },
                {
                  label: t('gallery.draft'),
                  images: currentDraft.entries.map((entry) => entry.image),
                },
                {
                  label: t('gallery.current'),
                  images: recovery.current.entries.map((entry) => entry.image),
                },
              ].map((group) => (
                <div key={group.label}>
                  <p className="mb-2 text-sm font-medium">{group.label}</p>
                  <div className="flex flex-wrap gap-2">
                    {group.images.map((image, index) =>
                      thumbnail(image, `${group.label} ${index + 1}`),
                    )}
                    {group.images.length === 0 && (
                      <p className="text-sm">{t('gallery.empty')}</p>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              variant="outline"
              disabled={!canRead || checking || save.isPending}
              onClick={() => void checkCurrent()}
            >
              {t('gallery.checkCurrent')}
            </Button>
            <Button
              variant="outline"
              disabled={
                !canRead || !recovery.current || checking || save.isPending
              }
              onClick={() => {
                if (
                  recovery.current &&
                  window.confirm(t('gallery.useCurrentConfirm'))
                ) {
                  client.setQueryData(key, recovery.current)
                  setDraft(null)
                  setRecovery(null)
                  setMessage('')
                  refreshRelated()
                }
              }}
            >
              {t('gallery.useCurrent')}
            </Button>
            <Button
              disabled={
                !canRead ||
                !canWrite ||
                !recovery.current ||
                galleryMatches(recovery.body, recovery.current) ||
                checking ||
                save.isPending
              }
              onClick={() => {
                if (
                  recovery.current &&
                  currentDraft &&
                  window.confirm(t('gallery.retryConfirm'))
                )
                  save.mutate(
                    galleryBody(currentDraft, recovery.current.version),
                  )
              }}
            >
              {t('gallery.retryReviewed')}
            </Button>
          </div>
        </div>
      )}
      {message && (
        <p role="status" className="text-sm">
          {message}
        </p>
      )}
    </section>
  )
}

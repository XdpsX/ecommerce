import type { GallerySlot } from '../model/productGalleryDraft'
import { useDirectUpload } from '@/features/media'
import type { PublicMediaImage } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductGalleryUploadSlot({
  shopId,
  slot,
  enabled,
  disabled,
  onStarted,
  onReady,
  onFailed,
  onQueue,
  onDiscard,
}: {
  shopId: string
  slot: GallerySlot
  enabled: boolean
  disabled: boolean
  onStarted: () => void
  onReady: (mediaId: string, image: PublicMediaImage) => void
  onFailed: () => void
  onQueue: (resume: boolean) => void
  onDiscard: () => void
}) {
  const { t } = useTranslation('products')
  const attempt = useRef(-1)
  const completed = useRef(false)
  const mounted = useRef(true)
  const observingResume = useRef(false)
  const sawPending = useRef(false)
  const initialError = useRef<string | undefined>(undefined)
  const upload = useDirectUpload({ kind: 'SHOP', shopId }, (result) => {
    if (!mounted.current) return
    completed.current = true
    onReady(result.mediaId, result.image)
  })
  const callbacks = useRef({ onStarted, onFailed, upload })
  useEffect(() => {
    callbacks.current = { onStarted, onFailed, upload }
  })
  useEffect(() => {
    mounted.current = true

    return () => {
      mounted.current = false
    }
  }, [])
  useEffect(() => {
    if (!enabled || !slot.file || attempt.current === slot.attempt) return
    attempt.current = slot.attempt
    completed.current = false
    callbacks.current.onStarted()
    if (slot.resume) {
      observingResume.current = true
      sawPending.current = false
      initialError.current = callbacks.current.upload.error
      callbacks.current.upload.resume()
    } else {
      void callbacks.current.upload.start(slot.file).finally(() => {
        if (mounted.current && !completed.current) callbacks.current.onFailed()
      })
    }
  }, [enabled, slot.attempt, slot.file, slot.resume])
  useEffect(() => {
    if (!observingResume.current) return
    if (upload.pending) sawPending.current = true
    else if (sawPending.current || upload.error !== initialError.current) {
      observingResume.current = false
      if (!completed.current) onFailed()
    }
  }, [upload.pending, upload.error, onFailed])

  return (
    <div className="grid gap-2">
      <p className="text-sm break-all">{slot.file?.name}</p>
      <p role="status" className="text-sm text-muted-foreground">
        {slot.state === 'queued'
          ? t('gallery.queued')
          : upload.pending
            ? t(`gallery.phases.${upload.phase ?? 'preparing'}`)
            : slot.state === 'failed'
              ? t('gallery.uploadFailed')
              : ''}
      </p>
      {upload.error && (
        <p role="alert" className="text-sm text-destructive">
          {t(`gallery.errors.${upload.error}`, {
            defaultValue: t('gallery.uploadFailed'),
          })}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        {slot.state === 'failed' && (
          <Button
            size="sm"
            variant="outline"
            disabled={disabled}
            onClick={() => onQueue(upload.recoveryAvailable)}
          >
            {upload.recoveryAvailable
              ? t('gallery.resume')
              : t('gallery.retry')}
          </Button>
        )}
        <Button
          size="sm"
          variant="outline"
          disabled={disabled}
          onClick={onDiscard}
        >
          {slot.state === 'uploading'
            ? t('gallery.cancel')
            : t('gallery.discardSlot')}
        </Button>
      </div>
    </div>
  )
}

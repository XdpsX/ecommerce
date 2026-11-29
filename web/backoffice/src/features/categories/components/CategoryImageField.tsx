import { mediaApi, useDirectUpload } from '@/features/media'
import { Button } from '@/shared/components/ui/button'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type ImageAction = 'KEEP' | 'SET' | 'REMOVE'

type CategoryImageFieldProps = {
  savedAssetId?: string | null
  action: ImageAction
  selectedAssetId?: string
  onSet: (id: string) => void
  onRemove: () => void
  onKeep: () => void
  onWorkflowChange?: (pending: boolean, recoveryAvailable: boolean) => void
}

export function CategoryImageField({
  savedAssetId,
  action,
  selectedAssetId,
  onSet,
  onRemove,
  onKeep,
  onWorkflowChange,
}: CategoryImageFieldProps) {
  const { t } = useTranslation('categories')
  const input = useRef<HTMLInputElement>(null)
  const [preview, setPreview] = useState<{
    assetId: string
    url?: string
    unavailable?: boolean
    expiresAt?: string
  }>()
  const [previewRequest, setPreviewRequest] = useState(0)
  const [previewPending, setPreviewPending] = useState(false)
  const [selectedFilename, setSelectedFilename] = useState('')
  const currentAssetId =
    action === 'REMOVE'
      ? undefined
      : action === 'SET'
        ? selectedAssetId
        : (savedAssetId ?? undefined)
  const ready = (id: string) => {
    onSet(id)
  }
  const upload = useDirectUpload(ready)

  useLayoutEffect(
    () => onWorkflowChange?.(upload.pending, upload.recoveryAvailable),
    [onWorkflowChange, upload.pending, upload.recoveryAvailable],
  )

  useEffect(() => {
    if (!currentAssetId) return
    const controller = new AbortController()
    void mediaApi
      .downloadLink(currentAssetId, controller.signal)
      .then((result) => {
        if (controller.signal.aborted) return
        const expiresAt = Date.parse(result.expiresAt)
        if (!Number.isFinite(expiresAt) || expiresAt <= Date.now()) {
          setPreview({ assetId: currentAssetId, unavailable: true })

          return
        }
        if (!controller.signal.aborted)
          setPreview({
            assetId: currentAssetId,
            url: result.url,
            expiresAt: result.expiresAt,
          })
      })
      .catch(() => {
        if (controller.signal.aborted) return
        setPreview({ assetId: currentAssetId, unavailable: true })
      })
      .finally(() => {
        if (!controller.signal.aborted) setPreviewPending(false)
      })

    return () => controller.abort()
  }, [currentAssetId, previewRequest])

  useEffect(() => {
    if (!preview?.url || !preview.expiresAt) return
    const expiresAt = Date.parse(preview.expiresAt)
    if (!Number.isFinite(expiresAt)) return
    let timeout = 0
    const expireWhenDue = () => {
      const remaining = expiresAt - Date.now()
      if (remaining <= 0) {
        setPreview({ assetId: preview.assetId, unavailable: true })

        return
      }
      timeout = window.setTimeout(
        expireWhenDue,
        Math.min(remaining, 2_147_000_000),
      )
    }
    expireWhenDue()

    return () => window.clearTimeout(timeout)
  }, [preview])

  const previewUrl =
    currentAssetId && preview?.assetId === currentAssetId
      ? preview.url
      : undefined
  const previewUnavailable =
    currentAssetId && preview?.assetId === currentAssetId && preview.unavailable

  const chooseFile = async (file: File | undefined) => {
    if (!file) return
    setSelectedFilename(file.name)
    upload.clearError()
    await upload.start(file)
    if (input.current) input.current.value = ''
  }

  return (
    <section
      className="grid gap-2 rounded-md border border-border bg-background p-3"
      aria-labelledby="category-image-title"
    >
      <div className="flex min-w-0 items-center justify-between gap-4">
        <div>
          <div className="flex items-baseline gap-2">
            <h3 id="category-image-title" className="m-0 text-sm font-semibold">
              {t('image.title')}
            </h3>
            <span className="text-[0.6875rem] text-muted-foreground">
              {t('image.optional')}
            </span>
          </div>
          <p className="mt-1 text-xs text-muted-foreground">
            {t('image.helper')}
          </p>
        </div>
        {previewUrl ? (
          <img
            className="size-14 shrink-0 rounded-sm border border-border object-cover"
            src={previewUrl}
            alt={t('image.previewAlt')}
            referrerPolicy="no-referrer"
            onError={() =>
              setPreview({ assetId: currentAssetId!, unavailable: true })
            }
          />
        ) : (
          <div
            className="grid size-14 shrink-0 place-items-center rounded-sm border border-border bg-muted px-1 text-center text-[0.625rem] text-muted-foreground"
            aria-label={t('image.placeholder')}
          >
            <span>
              {previewUnavailable
                ? t('image.unavailable')
                : t('image.noPreview')}
            </span>
            {currentAssetId && previewUnavailable && (
              <Button
                variant="secondary"
                disabled={previewPending}
                onClick={() => {
                  setPreviewPending(true)
                  setPreview({ assetId: currentAssetId })
                  setPreviewRequest((value) => value + 1)
                }}
              >
                {previewPending
                  ? t('image.loadingPreview')
                  : t('image.retryPreview')}
              </Button>
            )}
          </div>
        )}
      </div>
      <input
        ref={input}
        className="sr-only"
        type="file"
        accept="image/jpeg,image/png"
        aria-label={t('image.chooseFile')}
        disabled={upload.unavailable || upload.pending}
        onChange={(event) => void chooseFile(event.currentTarget.files?.[0])}
      />
      <div className="flex flex-wrap items-center justify-start gap-3">
        <Button
          variant="default"
          disabled={upload.unavailable || upload.pending}
          onClick={() => input.current?.click()}
        >
          {action === 'SET' ? t('image.replace') : t('image.upload')}
        </Button>
        {upload.pending && (
          <Button
            variant="outline"
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
            }}
          >
            {t('image.cancelUpload')}
          </Button>
        )}
        {upload.error && !upload.pending && (
          <Button
            variant="outline"
            onClick={() => {
              upload.cancel()
              upload.clearError()
              setSelectedFilename('')
              if (input.current) input.current.value = ''
            }}
          >
            {t('image.clearFailedUpload')}
          </Button>
        )}
        {(savedAssetId || action === 'SET') && action !== 'REMOVE' && (
          <Button
            variant="outline"
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
              onRemove()
            }}
          >
            {t('image.remove')}
          </Button>
        )}
        {action === 'REMOVE' && savedAssetId && (
          <Button
            variant="outline"
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
              onKeep()
            }}
          >
            {t('image.keepCurrent')}
          </Button>
        )}
        {upload.recoveryAvailable && !upload.pending && (
          <Button variant="outline" onClick={upload.resume}>
            {t('image.resumeVerification')}
          </Button>
        )}
      </div>
      {selectedFilename && (
        <p
          className="m-0 overflow-hidden text-xs text-ellipsis whitespace-nowrap text-muted-foreground"
          title={selectedFilename}
        >
          {selectedFilename}
        </p>
      )}
      {upload.unavailable && (
        <p className="text-xs font-normal text-muted-foreground">
          {t('image.unavailableForUpload')}
        </p>
      )}
      {upload.pending && (
        <p className="text-xs font-normal text-muted-foreground" role="status">
          {t(`image.phases.${upload.phase ?? 'preparing'}`)}
        </p>
      )}
      {upload.error && (
        <p className="text-[0.8125rem] text-destructive" role="alert">
          {t(`image.errors.${upload.error}`)}
        </p>
      )}
      {action === 'REMOVE' && (
        <p className="text-xs font-normal text-muted-foreground">
          {t('image.removalPending')}
        </p>
      )}
      {action === 'SET' && (
        <p className="text-xs font-normal text-muted-foreground">
          {t('image.readyToSave')}
        </p>
      )}
    </section>
  )
}

import { mediaApi, useDirectUpload } from '@/features/media'
import { Button } from '@/shared/components/ui/button'
import { LoaderCircle, RefreshCw } from 'lucide-react'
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
  }>()
  const [previewRequest, setPreviewRequest] = useState(0)
  const [previewPending, setPreviewPending] = useState(false)
  const [previewAutoRetryAsset, setPreviewAutoRetryAsset] = useState<string>()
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
      .downloadLink(currentAssetId, controller.signal, 'CATEGORY_PREVIEW')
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

  const previewUrl =
    currentAssetId && preview?.assetId === currentAssetId
      ? preview.url
      : undefined
  const previewUnavailable =
    currentAssetId && preview?.assetId === currentAssetId && preview.unavailable
  const previewIsPending = Boolean(
    currentAssetId && (previewPending || preview?.assetId !== currentAssetId),
  )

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
        <div
          className="relative grid size-14 shrink-0 place-items-center overflow-hidden rounded-sm border border-border bg-muted text-muted-foreground"
          aria-label={t('image.placeholder')}
        >
          {previewUrl ? (
            <img
              className="size-full object-cover"
              src={previewUrl}
              alt={t('image.previewAlt')}
              referrerPolicy="no-referrer"
              onError={() => {
                if (!currentAssetId) return
                if (previewAutoRetryAsset !== currentAssetId) {
                  setPreviewAutoRetryAsset(currentAssetId)
                  setPreviewPending(true)
                  setPreview({ assetId: currentAssetId })
                  setPreviewRequest((value) => value + 1)

                  return
                }
                setPreview({ assetId: currentAssetId, unavailable: true })
              }}
            />
          ) : previewIsPending ? (
            <LoaderCircle
              className="size-4 animate-spin"
              aria-label={t('image.loadingPreview')}
              role="status"
            />
          ) : (
            <span className="px-1 text-center text-[0.625rem] leading-tight">
              {previewUnavailable
                ? t('image.unavailable')
                : t('image.noPreview')}
            </span>
          )}
          {currentAssetId && previewUnavailable && !previewIsPending && (
            <Button
              type="button"
              variant="secondary"
              size="icon-xs"
              className="absolute right-0.5 bottom-0.5"
              aria-label={t('image.retryPreview')}
              disabled={previewIsPending}
              onClick={() => {
                setPreviewAutoRetryAsset(undefined)
                setPreviewPending(true)
                setPreview({ assetId: currentAssetId })
                setPreviewRequest((value) => value + 1)
              }}
            >
              <RefreshCw aria-hidden="true" />
            </Button>
          )}
        </div>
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

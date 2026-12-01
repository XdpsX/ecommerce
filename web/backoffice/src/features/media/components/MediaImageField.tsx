import { mediaApi } from '../api/media'
import { useDirectUpload } from '../hooks/useDirectUpload'
import { Button } from '@/shared/components/ui/button'
import { LoaderCircle, RefreshCw } from 'lucide-react'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'

export type MediaImageCopy = {
  title: string
  optional: string
  helper: string
  previewAlt: string
  placeholder: string
  noPreview: string
  unavailable: string
  retryPreview: string
  loadingPreview: string
  chooseFile: string
  upload: string
  replace: string
  remove: string
  keepCurrent: string
  cancelUpload: string
  unavailableForUpload: string
  clearFailedUpload: string
  phases: { preparing: string; uploading: string; verifying: string }
  resumeVerification: string
  removalPending: string
  readyToSave: string
  errors: Record<string, string>
}

type MediaImageFieldProps = {
  id: string
  copy: MediaImageCopy
  savedAssetId?: string | null | undefined
  action: 'KEEP' | 'SET' | 'REMOVE'
  selectedAssetId?: string | undefined
  fit?: 'cover' | 'contain'
  disabled?: boolean
  onSet: (id: string) => void
  onRemove: () => void
  onKeep: () => void
  onWorkflowChange?: (pending: boolean, recoveryAvailable: boolean) => void
}

export function MediaImageField({
  id,
  copy,
  savedAssetId,
  action,
  selectedAssetId,
  fit = 'cover',
  disabled = false,
  onSet,
  onRemove,
  onKeep,
  onWorkflowChange,
}: MediaImageFieldProps) {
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
  const upload = useDirectUpload(onSet)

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
        setPreview(
          !Number.isFinite(expiresAt) || expiresAt <= Date.now()
            ? { assetId: currentAssetId, unavailable: true }
            : { assetId: currentAssetId, url: result.url },
        )
      })
      .catch(() => {
        if (!controller.signal.aborted)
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
  const previewUnavailable = Boolean(
    currentAssetId &&
    preview?.assetId === currentAssetId &&
    preview.unavailable,
  )
  const previewIsPending = Boolean(
    currentAssetId && (previewPending || preview?.assetId !== currentAssetId),
  )
  const fitClass = fit === 'contain' ? 'object-contain' : 'object-cover'
  const chooseFile = async (file?: File) => {
    if (!file) return
    setSelectedFilename(file.name)
    upload.clearError()
    await upload.start(file)
    if (input.current) input.current.value = ''
  }

  return (
    <section
      className="grid gap-2 rounded-md border border-border bg-background p-3"
      aria-labelledby={`${id}-title`}
    >
      <div className="flex min-w-0 items-center justify-between gap-4">
        <div>
          <div className="flex items-baseline gap-2">
            <h3 id={`${id}-title`} className="m-0 text-sm font-semibold">
              {copy.title}
            </h3>
            <span className="text-[0.6875rem] text-muted-foreground">
              {copy.optional}
            </span>
          </div>
          <p className="mt-1 text-xs text-muted-foreground">{copy.helper}</p>
        </div>
        <div
          className="relative grid size-14 shrink-0 place-items-center overflow-hidden rounded-sm border border-border bg-muted text-muted-foreground"
          aria-label={copy.placeholder}
        >
          {previewUrl ? (
            <img
              className={`size-full ${fitClass}`}
              src={previewUrl}
              alt={copy.previewAlt}
              referrerPolicy="no-referrer"
              onError={() => {
                if (!currentAssetId) return
                if (previewAutoRetryAsset !== currentAssetId) {
                  setPreviewAutoRetryAsset(currentAssetId)
                  setPreviewPending(true)
                  setPreview({ assetId: currentAssetId })
                  setPreviewRequest((value) => value + 1)
                } else
                  setPreview({ assetId: currentAssetId, unavailable: true })
              }}
            />
          ) : previewIsPending ? (
            <LoaderCircle
              className="size-4 animate-spin"
              aria-label={copy.loadingPreview}
              role="status"
            />
          ) : (
            <span className="px-1 text-center text-[0.625rem] leading-tight">
              {previewUnavailable ? copy.unavailable : copy.noPreview}
            </span>
          )}
          {currentAssetId && previewUnavailable && !previewIsPending && (
            <Button
              type="button"
              variant="secondary"
              size="icon-xs"
              className="absolute right-0.5 bottom-0.5"
              aria-label={copy.retryPreview}
              disabled={disabled || previewIsPending}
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
        aria-label={copy.chooseFile}
        disabled={disabled || upload.unavailable || upload.pending}
        onChange={(event) => void chooseFile(event.currentTarget.files?.[0])}
      />
      <div className="flex flex-wrap items-center justify-start gap-3">
        <Button
          type="button"
          disabled={disabled || upload.unavailable || upload.pending}
          onClick={() => input.current?.click()}
        >
          {action === 'SET' ? copy.replace : copy.upload}
        </Button>
        {upload.pending && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
            }}
          >
            {copy.cancelUpload}
          </Button>
        )}
        {upload.error && !upload.pending && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={() => {
              upload.cancel()
              upload.clearError()
              setSelectedFilename('')
              if (input.current) input.current.value = ''
            }}
          >
            {copy.clearFailedUpload}
          </Button>
        )}
        {(savedAssetId || action === 'SET') && action !== 'REMOVE' && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
              onRemove()
            }}
          >
            {copy.remove}
          </Button>
        )}
        {action === 'REMOVE' && savedAssetId && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={() => {
              upload.cancel()
              setSelectedFilename('')
              onKeep()
            }}
          >
            {copy.keepCurrent}
          </Button>
        )}
        {upload.recoveryAvailable && !upload.pending && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={upload.resume}
          >
            {copy.resumeVerification}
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
          {copy.unavailableForUpload}
        </p>
      )}
      {upload.pending && (
        <p className="text-xs font-normal text-muted-foreground" role="status">
          {copy.phases[upload.phase ?? 'preparing']}
        </p>
      )}
      {upload.error && (
        <p className="text-[0.8125rem] text-destructive" role="alert">
          {copy.errors[upload.error] ?? copy.errors.unavailable}
        </p>
      )}
      {action === 'REMOVE' && (
        <p className="text-xs font-normal text-muted-foreground">
          {copy.removalPending}
        </p>
      )}
      {action === 'SET' && (
        <p className="text-xs font-normal text-muted-foreground">
          {copy.readyToSave}
        </p>
      )}
    </section>
  )
}

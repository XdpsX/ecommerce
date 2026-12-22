import type { MediaScope } from '../api/media'
import { mediaApi, platformMediaScope } from '../api/media'
import type { ReadyMediaUpload } from '../hooks/useDirectUpload'
import { useDirectUpload } from '../hooks/useDirectUpload'
import { ApiError } from '@/shared/api/client'
import type { PublicMediaImage } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useCallback, useLayoutEffect, useRef, useState } from 'react'

export type MediaImageCopy = {
  title: string
  optional: string
  helper: string
  previewAlt: string
  placeholder: string
  noPreview: string
  unavailable: string
  chooseFile: string
  upload: string
  replace: string
  remove: string
  keepCurrent: string
  cancelUpload: string
  unavailableForUpload: string
  compatibility: string
  direct: string
  compatibilityUnavailable: string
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
  savedImage?: PublicMediaImage | null | undefined
  action: 'KEEP' | 'SET' | 'REMOVE'
  selectedAssetId?: string | undefined
  fit?: 'cover' | 'contain'
  scope?: MediaScope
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
  savedImage,
  action,
  selectedAssetId,
  fit = 'cover',
  scope = platformMediaScope,
  disabled = false,
  onSet,
  onRemove,
  onKeep,
  onWorkflowChange,
}: MediaImageFieldProps) {
  const input = useRef<HTMLInputElement>(null)
  const [uploadedImage, setUploadedImage] = useState<PublicMediaImage>()
  const [mode, setMode] = useState<'direct' | 'compatibility'>('direct')
  const [compatibilityPending, setCompatibilityPending] = useState(false)
  const [compatibilityError, setCompatibilityError] = useState<string>()
  const compatibilityController = useRef<AbortController | undefined>(undefined)
  const scopeKey = scope.kind === 'SHOP' ? `SHOP:${scope.shopId}` : 'PLATFORM'
  const previousScopeKey = useRef(scopeKey)
  const [failedImageId, setFailedImageId] = useState<string>()
  const [selectedFilename, setSelectedFilename] = useState('')
  const currentAssetId =
    action === 'REMOVE'
      ? undefined
      : action === 'SET'
        ? selectedAssetId
        : (savedAssetId ?? undefined)
  const upload = useDirectUpload(scope, (result: ReadyMediaUpload) => {
    setUploadedImage(result.image)
    onSet(result.mediaId)
  })
  const cancelPreviousUpload = upload.cancel
  const pending = upload.pending || compatibilityPending
  const currentImage =
    action === 'REMOVE'
      ? undefined
      : action === 'SET'
        ? uploadedImage?.id === selectedAssetId
          ? uploadedImage
          : undefined
        : (savedImage ?? undefined)
  const previewUrl =
    currentImage?.id === failedImageId ? undefined : currentImage?.previewUrl
  const previewUnavailable = Boolean(currentAssetId && !previewUrl)
  const cancelCompatibilityUpload = useCallback(() => {
    const active = compatibilityController.current
    if (!active) return
    compatibilityController.current = undefined
    active.abort()
    setCompatibilityPending(false)
  }, [])

  useLayoutEffect(() => {
    if (previousScopeKey.current === scopeKey) return
    previousScopeKey.current = scopeKey
    cancelPreviousUpload()
    cancelCompatibilityUpload()
    setUploadedImage(undefined)
    setSelectedFilename('')
  }, [scopeKey, cancelCompatibilityUpload, cancelPreviousUpload])

  useLayoutEffect(
    () => onWorkflowChange?.(pending, upload.recoveryAvailable),
    [onWorkflowChange, pending, upload.recoveryAvailable],
  )
  const fitClass = fit === 'contain' ? 'object-contain' : 'object-cover'
  const chooseFile = async (file?: File) => {
    if (!file) return
    setSelectedFilename(file.name)
    setUploadedImage(undefined)
    setFailedImageId(undefined)
    upload.clearError()
    setCompatibilityError(undefined)
    if (mode === 'direct') {
      await upload.start(file)
    } else {
      const active = new AbortController()
      compatibilityController.current = active
      setCompatibilityPending(true)
      try {
        const result = await mediaApi.uploadCompatibility(file, active.signal)
        if (
          !active.signal.aborted &&
          compatibilityController.current === active &&
          result.image &&
          scope.kind === 'PLATFORM'
        ) {
          setUploadedImage(result.image)
          onSet(result.id)
        }
      } catch (error) {
        if (!active.signal.aborted) {
          setCompatibilityError(
            error instanceof ApiError && error.status === 401
              ? 'sessionExpired'
              : error instanceof ApiError && error.status === 403
                ? 'forbidden'
                : error instanceof ApiError && error.status === 503
                  ? 'unavailable'
                  : 'uploadFailed',
          )
        }
      } finally {
        if (compatibilityController.current === active) {
          compatibilityController.current = undefined
          setCompatibilityPending(false)
        }
      }
    }
    if (input.current) input.current.value = ''
  }

  const cancelUpload = () => {
    if (compatibilityPending) {
      cancelCompatibilityUpload()
    } else upload.cancel()
    setSelectedFilename('')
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
              onError={() => setFailedImageId(currentImage?.id)}
            />
          ) : (
            <span className="px-1 text-center text-[0.625rem] leading-tight">
              {previewUnavailable ? copy.unavailable : copy.noPreview}
            </span>
          )}
        </div>
      </div>
      <input
        ref={input}
        className="sr-only"
        type="file"
        accept="image/jpeg,image/png"
        aria-label={copy.chooseFile}
        disabled={
          disabled || (mode === 'direct' && upload.unavailable) || pending
        }
        onChange={(event) => void chooseFile(event.currentTarget.files?.[0])}
      />
      {scope.kind === 'PLATFORM' && (
        <fieldset
          className="m-0 flex flex-wrap gap-4 border-0 p-0"
          disabled={disabled || pending}
        >
          <legend className="sr-only">{copy.title}</legend>
          <label className="flex items-center gap-2 text-xs">
            <input
              type="radio"
              name={`${id}-upload-mode`}
              checked={mode === 'direct'}
              onChange={() => setMode('direct')}
            />
            {copy.direct}
          </label>
          <label className="flex items-center gap-2 text-xs">
            <input
              type="radio"
              name={`${id}-upload-mode`}
              checked={mode === 'compatibility'}
              onChange={() => setMode('compatibility')}
            />
            {copy.compatibility}
          </label>
        </fieldset>
      )}
      <div className="flex flex-wrap items-center justify-start gap-3">
        <Button
          type="button"
          disabled={
            disabled || pending || (mode === 'direct' && upload.unavailable)
          }
          onClick={() => input.current?.click()}
        >
          {action === 'SET' ? copy.replace : copy.upload}
        </Button>
        {pending && (
          <Button
            type="button"
            variant="outline"
            disabled={disabled}
            onClick={cancelUpload}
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
              cancelCompatibilityUpload()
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
              cancelCompatibilityUpload()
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
      {upload.unavailable && mode === 'direct' && scope.kind === 'PLATFORM' && (
        <p className="text-xs font-normal text-muted-foreground">
          {copy.compatibilityUnavailable}
        </p>
      )}
      {(upload.unavailable || compatibilityError === 'unavailable') && (
        <p className="text-xs font-normal text-muted-foreground">
          {copy.unavailableForUpload}
        </p>
      )}
      {pending && (
        <p className="text-xs font-normal text-muted-foreground" role="status">
          {copy.phases[upload.phase ?? 'preparing']}
        </p>
      )}
      {(upload.error || compatibilityError) && (
        <p className="text-[0.8125rem] text-destructive" role="alert">
          {copy.errors[compatibilityError ?? upload.error ?? ''] ??
            copy.errors.unavailable}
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

import type { MediaScope } from '../api/media'
import { mediaApi } from '../api/media'
import { uploadImageBytes } from '../api/providerUpload'
import { ApiError } from '@/shared/api/client'
import type {
  PublicMediaImage,
  UploadIntentResult,
} from '@/shared/api/generated/model'
import { useCallback, useEffect, useRef, useState } from 'react'

const pollingDelays = [300, 500, 800, 1300, 2000]
const maxFileBytes = 5 * 1024 * 1024
export type DirectUploadPhase = 'preparing' | 'uploading' | 'verifying'

export type ReadyMediaUpload = { mediaId: string; image: PublicMediaImage }

function readyResult(
  result: UploadIntentResult | undefined,
): ReadyMediaUpload | undefined {
  return result?.status === 'READY' &&
    result.mediaId &&
    result.image?.id === result.mediaId
    ? { mediaId: result.mediaId, image: result.image }
    : undefined
}

function failureMessage(error: unknown) {
  if (error instanceof ApiError && error.status === 503) return 'unavailable'
  if (error instanceof ApiError && error.status === 403) return 'forbidden'
  if (error instanceof ApiError && error.status === 401) return 'sessionExpired'
  if (error instanceof ApiError && error.status === 429) return 'quota'
  if (error instanceof DOMException && error.name === 'AbortError')
    return 'cancelled'
  if (error instanceof Error && error.message.includes('invalid destination'))
    return 'invalidInstruction'

  return 'uploadFailed'
}

function mustStop(error: unknown) {
  return error instanceof ApiError && [401, 403, 429].includes(error.status)
}

async function wait(milliseconds: number, signal: AbortSignal) {
  await new Promise<void>((resolve, reject) => {
    let timeout = 0
    const onAbort = () => {
      window.clearTimeout(timeout)
      signal.removeEventListener('abort', onAbort)
      reject(new DOMException('Upload was cancelled.', 'AbortError'))
    }
    if (signal.aborted) {
      onAbort()

      return
    }
    timeout = window.setTimeout(() => {
      signal.removeEventListener('abort', onAbort)
      resolve()
    }, milliseconds)
    signal.addEventListener('abort', onAbort, { once: true })
  })
}

async function inspectUntilReady(
  scope: MediaScope,
  intentId: string,
  signal: AbortSignal,
) {
  let result: UploadIntentResult | undefined
  try {
    const first = await mediaApi.complete(scope, [intentId], signal)
    result = first.items.find((item) => item.intentId === intentId)
  } catch (error) {
    if (signal.aborted) throw error
    if (mustStop(error)) throw error
    // Completion may have committed while its response was lost; poll this intent.
  }
  if (readyResult(result)) return result
  if (result && result.status !== 'PENDING' && result.errorCode !== 'RETRYABLE')
    return result

  let lastStatusError: unknown
  for (const delay of pollingDelays) {
    await wait(delay, signal)
    try {
      const status = await mediaApi.status(scope, [intentId], signal)
      result = status.items.find((item) => item.intentId === intentId)
    } catch (error) {
      if (signal.aborted) throw error
      if (mustStop(error)) throw error
      lastStatusError = error
      continue
    }
    if (readyResult(result)) return result
    if (
      result &&
      result.status !== 'PENDING' &&
      result.errorCode !== 'RETRYABLE'
    )
      return result
  }

  if (lastStatusError) throw lastStatusError

  return result
}

export function useDirectUpload(
  scope: MediaScope,
  onReady: (result: ReadyMediaUpload) => void,
) {
  const controller = useRef<AbortController | undefined>(undefined)
  const generation = useRef(0)
  const [pending, setPending] = useState(false)
  const [phase, setPhase] = useState<DirectUploadPhase>()
  const [error, setError] = useState<string>()
  const [unavailable, setUnavailable] = useState(false)
  const [pendingIntent, setPendingIntent] = useState<{
    id: string
    expiresAt: string
    scope: MediaScope
  }>()

  const cancel = useCallback(() => {
    generation.current++
    controller.current?.abort()
    controller.current = undefined
    setPending(false)
    setPhase(undefined)
    setPendingIntent(undefined)
  }, [])

  const inspectKnownIntent = useCallback(
    async (intentId: string, expiresAt: string, intentScope: MediaScope) => {
      if (Date.parse(expiresAt) <= Date.now()) {
        setPendingIntent(undefined)
        setError('intentExpired')

        return
      }
      cancel()
      setPendingIntent({ id: intentId, expiresAt, scope: intentScope })
      const currentGeneration = generation.current
      const active = new AbortController()
      controller.current = active
      setError(undefined)
      setUnavailable(false)
      setPending(true)
      setPhase('verifying')
      try {
        const result = await inspectUntilReady(
          intentScope,
          intentId,
          active.signal,
        )
        const ready = readyResult(result)
        if (ready) {
          setPendingIntent(undefined)
          if (
            generation.current === currentGeneration &&
            !active.signal.aborted
          )
            onReady(ready)
        } else if (
          result?.status === 'PENDING' ||
          result?.errorCode === 'RETRYABLE' ||
          !result
        ) {
          setPendingIntent({ id: intentId, expiresAt, scope: intentScope })
          setError(
            result?.errorCode === 'RETRYABLE' ? 'RETRYABLE' : 'stillProcessing',
          )
        } else {
          setPendingIntent(undefined)
          setError(
            result.errorCode ? String(result.errorCode) : String(result.status),
          )
        }
      } catch (caught) {
        if (generation.current === currentGeneration) {
          const key = failureMessage(caught)
          setError(key)
          if (key === 'unavailable') setUnavailable(true)
        }
      } finally {
        if (generation.current === currentGeneration) {
          setPending(false)
          setPhase(undefined)
        }
      }
    },
    [cancel, onReady],
  )

  const start = useCallback(
    async (file: File) => {
      const operationScope: MediaScope = { ...scope }
      if (file.type !== 'image/jpeg' && file.type !== 'image/png') {
        setError('unsupportedFile')

        return
      }
      if (file.size < 1 || file.size > maxFileBytes) {
        setError('fileTooLarge')

        return
      }

      cancel()
      const currentGeneration = generation.current
      const active = new AbortController()
      controller.current = active
      setError(undefined)
      setUnavailable(false)
      setPending(true)
      setPhase('preparing')
      try {
        const clientFileId = crypto.randomUUID()
        const instructions = await mediaApi.createIntents(
          operationScope,
          {
            files: [
              {
                clientFileId,
                filename: file.name.slice(0, 255) || 'image',
                contentType: file.type,
                sizeBytes: file.size,
              },
            ],
          },
          active.signal,
        )
        const instruction = instructions.items.find(
          (item) => item.clientFileId === clientFileId,
        )
        if (!instruction)
          throw new Error(
            'The upload service returned no matching instruction.',
          )
        setPendingIntent({
          id: instruction.intentId,
          expiresAt: instruction.expiresAt,
          scope: operationScope,
        })

        try {
          setPhase('uploading')
          await uploadImageBytes(instruction, file, active.signal)
        } catch (uploadError) {
          if (active.signal.aborted) throw uploadError
          // A network error can hide a successful provider write. Ask Media to inspect
          // the known intent instead of creating a second authorization.
        }

        setPhase('verifying')
        const result = await inspectUntilReady(
          operationScope,
          instruction.intentId,
          active.signal,
        )
        const ready = readyResult(result)
        if (!ready) {
          const failure =
            result?.status === 'PENDING'
              ? 'stillProcessing'
              : result?.errorCode
                ? String(result.errorCode)
                : result?.status
                  ? String(result.status)
                  : 'uploadFailed'
          setError(failure)
          if (
            result &&
            result.status !== 'PENDING' &&
            result.errorCode !== 'RETRYABLE'
          )
            setPendingIntent(undefined)

          return
        }
        setPendingIntent(undefined)
        if (generation.current === currentGeneration && !active.signal.aborted)
          onReady(ready)
      } catch (caught) {
        if (generation.current === currentGeneration) {
          const key = failureMessage(caught)
          setError(key)
          if (key === 'unavailable') setUnavailable(true)
        }
      } finally {
        if (generation.current === currentGeneration) {
          setPending(false)
          setPhase(undefined)
        }
      }
    },
    [cancel, onReady, scope],
  )

  useEffect(
    () => () => {
      generation.current++
      controller.current?.abort()
    },
    [],
  )

  return {
    start,
    resume: () => {
      if (pendingIntent)
        void inspectKnownIntent(
          pendingIntent.id,
          pendingIntent.expiresAt,
          pendingIntent.scope,
        )
    },
    recoveryAvailable: Boolean(pendingIntent),
    cancel,
    pending,
    phase,
    error,
    clearError: () => {
      setError(undefined)
      setUnavailable(false)
    },
    unavailable,
  }
}

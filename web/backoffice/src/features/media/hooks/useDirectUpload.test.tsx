import { useDirectUpload } from './useDirectUpload'
import type {
  CreateUploadIntentBatchResult,
  UploadIntentBatchResult,
} from '@/shared/api/generated/model'
import { act, cleanup, renderHook, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  createIntents: vi.fn(),
  complete: vi.fn(),
  status: vi.fn(),
  upload: vi.fn(),
}))

vi.mock('../api/media', () => ({
  mediaApi: {
    createIntents: mocks.createIntents,
    complete: mocks.complete,
    status: mocks.status,
  },
}))
vi.mock('../api/providerUpload', () => ({ uploadImageBytes: mocks.upload }))

const intentId = 'intent-123'
const mediaId = '33333333-3333-4333-8333-333333333333'
const image = {
  id: mediaId,
  url: 'https://res.cloudinary.com/demo/image/upload/item.svg',
  thumbnailUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_96,w_96/item.svg',
  previewUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/item.svg',
}

afterEach(() => {
  cleanup()
  vi.useRealTimers()
  vi.resetAllMocks()
})

describe('direct upload intent recovery', () => {
  it('reports preparation, provider upload and verification phases in order', async () => {
    let resolveInstructions!: (result: CreateUploadIntentBatchResult) => void
    let finishProviderUpload!: () => void
    let finishVerification!: (result: UploadIntentBatchResult) => void
    mocks.createIntents.mockImplementation(
      () =>
        new Promise<CreateUploadIntentBatchResult>((resolve) => {
          resolveInstructions = resolve
        }),
    )
    mocks.upload.mockImplementation(
      () =>
        new Promise<void>((resolve) => {
          finishProviderUpload = resolve
        }),
    )
    mocks.complete.mockImplementation(
      () =>
        new Promise<UploadIntentBatchResult>((resolve) => {
          finishVerification = resolve
        }),
    )
    const { result } = renderHook(() =>
      useDirectUpload({ kind: 'PLATFORM' }, vi.fn()),
    )
    let started!: Promise<void>
    await act(async () => {
      started = result.current.start(
        new File(['image'], 'category.png', { type: 'image/png' }),
      )
      await waitFor(() => expect(mocks.createIntents).toHaveBeenCalledOnce())
    })
    expect(result.current.phase).toBe('preparing')

    const request = mocks.createIntents.mock.calls[0]?.[1] as {
      files: { clientFileId: string }[]
    }
    await act(async () => {
      resolveInstructions({
        items: [
          {
            clientFileId: request.files[0]?.clientFileId ?? '',
            intentId,
            uploadUrl: 'https://api.cloudinary.com/v1_1/demo/image/upload',
            fields: { api_key: 'public', signature: 'signed', timestamp: '1' },
            expiresAt: '2099-11-16T00:15:00Z',
          },
        ],
      })
      await waitFor(() => expect(mocks.upload).toHaveBeenCalledOnce())
    })
    expect(result.current.phase).toBe('uploading')

    await act(async () => {
      finishProviderUpload()
      await waitFor(() => expect(mocks.complete).toHaveBeenCalledOnce())
    })
    expect(result.current.phase).toBe('verifying')

    await act(async () => {
      finishVerification({
        items: [{ intentId, status: 'READY', mediaId, image }],
      })
      await started
    })
    expect(result.current.phase).toBeUndefined()
  })

  it('resumes a PENDING intent and selects READY without creating another intent', async () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-11-16T00:00:00Z'))
    mocks.createIntents.mockImplementation(
      (_scope: unknown, body: { files: { clientFileId: string }[] }) =>
        ({
          items: [
            {
              clientFileId: body.files[0]?.clientFileId ?? '',
              intentId,
              uploadUrl: 'https://api.cloudinary.com/v1_1/demo/image/upload',
              fields: {
                api_key: 'public',
                signature: 'signed',
                timestamp: '1',
              },
              expiresAt: '2026-11-16T00:15:00Z',
            },
          ],
        }) satisfies CreateUploadIntentBatchResult,
    )
    mocks.upload.mockResolvedValue(undefined)
    mocks.complete.mockResolvedValue({
      items: [{ intentId, status: 'PENDING' }],
    } satisfies UploadIntentBatchResult)
    mocks.status.mockResolvedValue({
      items: [{ intentId, status: 'PENDING' }],
    } satisfies UploadIntentBatchResult)
    const onReady = vi.fn()
    const { result } = renderHook(() =>
      useDirectUpload({ kind: 'PLATFORM' }, onReady),
    )
    const file = new File(['image'], 'category.png', { type: 'image/png' })

    await act(async () => {
      const started = result.current.start(file)
      await vi.runAllTimersAsync()
      await started
    })
    expect(result.current.recoveryAvailable).toBe(true)
    expect(result.current.pending).toBe(false)
    expect(mocks.createIntents).toHaveBeenCalledOnce()
    expect(result.current.error).toBe('stillProcessing')

    mocks.complete.mockResolvedValueOnce({
      items: [{ intentId, status: 'PENDING' }],
    } satisfies UploadIntentBatchResult)
    mocks.status.mockResolvedValueOnce({
      items: [{ intentId, status: 'READY', mediaId, image }],
    } satisfies UploadIntentBatchResult)
    await act(async () => {
      result.current.resume()
      await vi.runAllTimersAsync()
      await Promise.resolve()
    })

    expect(mocks.createIntents).toHaveBeenCalledOnce()
    expect(result.current.recoveryAvailable).toBe(false)
    expect(onReady).toHaveBeenCalledOnce()
  })

  it('invalidates a late READY result after cancellation', async () => {
    let finishInspection!: (result: UploadIntentBatchResult) => void
    mocks.createIntents.mockImplementation(
      (_scope: unknown, body: { files: { clientFileId: string }[] }) => ({
        items: [
          {
            clientFileId: body.files[0]?.clientFileId ?? '',
            intentId,
            uploadUrl: 'https://api.cloudinary.com/v1_1/demo/image/upload',
            fields: { api_key: 'public', signature: 'signed', timestamp: '1' },
            expiresAt: '2099-11-16T00:15:00Z',
          },
        ],
      }),
    )
    mocks.upload.mockResolvedValue(undefined)
    mocks.complete.mockImplementation(
      () =>
        new Promise<UploadIntentBatchResult>((resolve) => {
          finishInspection = resolve
        }),
    )
    const onReady = vi.fn()
    const { result } = renderHook(() =>
      useDirectUpload({ kind: 'SHOP', shopId: mediaId }, onReady),
    )
    const file = new File(['image'], 'category.png', { type: 'image/png' })
    let started!: Promise<void>
    await act(async () => {
      started = result.current.start(file)
      await waitFor(() => expect(mocks.complete).toHaveBeenCalledOnce())
    })
    expect(mocks.createIntents.mock.calls[0]?.[0]).toEqual({
      kind: 'SHOP',
      shopId: mediaId,
    })
    act(() => result.current.cancel())
    finishInspection({ items: [{ intentId, status: 'READY', mediaId, image }] })
    await act(async () => started)

    expect(mocks.complete).toHaveBeenCalledOnce()
    expect(mocks.status).not.toHaveBeenCalled()
    expect(onReady).not.toHaveBeenCalled()
  })
})

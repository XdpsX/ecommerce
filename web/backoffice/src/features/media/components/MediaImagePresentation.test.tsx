import { mediaApi } from '../api/media'
import { type MediaImageCopy, MediaImageField } from './MediaImageField'
import { MediaImageThumbnail } from './MediaImageThumbnail'
import type { MediaAsset } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.mock('../hooks/useDirectUpload', () => ({
  useDirectUpload: () => ({
    start: vi.fn(),
    resume: vi.fn(),
    cancel: vi.fn(),
    clearError: vi.fn(),
    pending: false,
    recoveryAvailable: false,
    unavailable: false,
  }),
}))

const image = {
  id: '22222222-2222-4222-8222-222222222222',
  url: 'https://res.cloudinary.com/demo/image/upload/brand.svg',
  thumbnailUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_96,w_96/brand.svg',
  previewUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/brand.svg',
}

const copy: MediaImageCopy = {
  title: 'Brand logo',
  optional: 'Optional',
  helper: 'JPEG or PNG',
  previewAlt: 'Current brand logo',
  placeholder: 'Logo preview unavailable',
  noPreview: 'No logo selected',
  unavailable: 'Logo unavailable',
  chooseFile: 'Choose logo',
  upload: 'Upload logo',
  replace: 'Replace logo',
  remove: 'Remove logo',
  keepCurrent: 'Keep logo',
  cancelUpload: 'Cancel upload',
  unavailableForUpload: 'Media unavailable',
  compatibility: 'Compatibility upload',
  direct: 'Direct upload',
  compatibilityUnavailable: 'Direct upload unavailable',
  clearFailedUpload: 'Clear failed upload',
  phases: {
    preparing: 'Preparing',
    uploading: 'Uploading',
    verifying: 'Verifying',
  },
  resumeVerification: 'Resume',
  removalPending: 'Logo will be removed',
  readyToSave: 'Logo is ready',
  errors: { unavailable: 'Upload unavailable' },
}

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

describe('Media image presentation', () => {
  it('renders verified public image snapshots without requesting media metadata', () => {
    const onRequest = vi.fn()
    const originalFetch = globalThis.fetch
    globalThis.fetch = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      onRequest(input, init)

      return originalFetch(input, init)
    })
    render(
      <>
        <MediaImageThumbnail
          fit="contain"
          image={image}
          label="Logo"
          alt="Logo thumbnail"
          unavailable="Unavailable"
          loading="Loading"
          empty="Empty"
        />
        <MediaImageField
          id="brand-logo"
          copy={copy}
          fit="contain"
          savedAssetId={image.id}
          savedImage={image}
          action="KEEP"
          onSet={vi.fn()}
          onRemove={vi.fn()}
          onKeep={vi.fn()}
        />
      </>,
    )
    expect(screen.getByRole('img', { name: 'Logo thumbnail' })).toHaveAttribute(
      'src',
      image.thumbnailUrl,
    )
    expect(
      screen.getByRole('img', { name: 'Current brand logo' }),
    ).toHaveAttribute('src', image.previewUrl)
    expect(onRequest).not.toHaveBeenCalled()
    globalThis.fetch = originalFetch
  })

  it('keeps failed URLs as placeholders but loads a replacement image', () => {
    const props = {
      image,
      label: 'Category',
      alt: 'Category image',
      unavailable: 'Unavailable',
      loading: 'Loading',
      empty: 'Empty',
    }
    const { rerender } = render(<MediaImageThumbnail {...props} />)
    const thumbnail = screen.getByRole('img', { name: 'Category image' })
    expect(thumbnail).toHaveClass('object-cover')
    fireEvent.error(thumbnail)
    expect(screen.getByRole('img', { name: 'Unavailable' })).toBeInTheDocument()
    rerender(<MediaImageThumbnail {...props} />)
    expect(
      screen.queryByRole('img', { name: 'Category image' }),
    ).not.toBeInTheDocument()
    const replacement = {
      ...image,
      thumbnailUrl: `${image.thumbnailUrl}?replacement`,
    }
    rerender(<MediaImageThumbnail {...props} image={replacement} />)
    expect(screen.getByRole('img', { name: 'Category image' })).toHaveAttribute(
      'src',
      replacement.thumbnailUrl,
    )
  })

  it('exposes compatibility upload only for Platform and sends bytes only after explicit selection', async () => {
    const user = userEvent.setup()
    const onSet = vi.fn()
    const requestReceived = vi.fn()
    server.use(
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.post('*/api/media/admin/media', ({ request }) => {
        requestReceived(request.headers.get('content-type'))

        return HttpResponse.json({ id: image.id, image }, { status: 201 })
      }),
    )
    render(
      <MediaImageField
        id="platform-image"
        copy={copy}
        action="KEEP"
        onSet={onSet}
        onRemove={vi.fn()}
        onKeep={vi.fn()}
      />,
    )

    await user.click(
      screen.getByRole('radio', { name: 'Compatibility upload' }),
    )
    await user.upload(
      screen.getByLabelText('Choose logo'),
      new File(['image'], 'logo.png', { type: 'image/png' }),
    )
    await waitFor(() => expect(requestReceived).toHaveBeenCalledOnce())
    expect(requestReceived).toHaveBeenCalledWith(
      expect.stringContaining('multipart/form-data'),
    )
    expect(onSet).toHaveBeenCalledWith(image.id)
    expect(
      screen.queryByRole('radio', { name: 'Compatibility upload' }),
    ).toBeInTheDocument()
  })

  it('does not apply a compatibility upload that finishes after Remove', async () => {
    const user = userEvent.setup()
    const onSet = vi.fn()
    const onRemove = vi.fn()
    let completeUpload: ((value: MediaAsset) => void) | undefined
    let requestSignal: AbortSignal | undefined
    vi.spyOn(mediaApi, 'uploadCompatibility').mockImplementation(
      (_file, signal) => {
        requestSignal = signal

        return new Promise((resolve) => {
          completeUpload = resolve
        })
      },
    )
    render(
      <MediaImageField
        id="platform-image"
        copy={copy}
        savedAssetId={image.id}
        action="KEEP"
        onSet={onSet}
        onRemove={onRemove}
        onKeep={vi.fn()}
      />,
    )

    await user.click(
      screen.getByRole('radio', { name: 'Compatibility upload' }),
    )
    await user.upload(
      screen.getByLabelText('Choose logo'),
      new File(['image'], 'logo.png', { type: 'image/png' }),
    )
    await waitFor(() => expect(completeUpload).toBeDefined())
    await user.click(screen.getByRole('button', { name: 'Remove logo' }))

    expect(requestSignal?.aborted).toBe(true)
    expect(onRemove).toHaveBeenCalledOnce()
    completeUpload?.({
      id: image.id,
      status: 'READY',
      mediaType: 'image/png',
      byteSize: 5,
      width: 1,
      height: 1,
      uploadedBy: '11111111-1111-4111-8111-111111111111',
      createdAt: '2026-12-20T00:00:00Z',
      uploadedAt: '2026-12-20T00:00:00Z',
      scope: 'PLATFORM',
      shopId: null,
      image,
    })
    await waitFor(() => expect(onSet).not.toHaveBeenCalled())
  })

  it('does not expose Platform compatibility upload to Shop-scoped editors', () => {
    render(
      <MediaImageField
        id="shop-image"
        copy={copy}
        scope={{ kind: 'SHOP', shopId: image.id }}
        action="KEEP"
        onSet={vi.fn()}
        onRemove={vi.fn()}
        onKeep={vi.fn()}
      />,
    )
    expect(
      screen.queryByRole('radio', { name: 'Compatibility upload' }),
    ).not.toBeInTheDocument()
  })
})

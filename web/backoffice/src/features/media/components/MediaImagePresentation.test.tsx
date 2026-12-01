import { type MediaImageCopy, MediaImageField } from './MediaImageField'
import { MediaImageThumbnail } from './MediaImageThumbnail'
import { server } from '@/test/server'
import { TestQueryProvider } from '@/test/TestQueryProvider'
import { cleanup, render, screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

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

const assetId = '22222222-2222-4222-8222-222222222222'
const copy: MediaImageCopy = {
  title: 'Brand logo',
  optional: 'Optional',
  helper: 'JPEG or PNG',
  previewAlt: 'Current brand logo',
  placeholder: 'Logo preview unavailable',
  noPreview: 'No logo selected',
  unavailable: 'Logo unavailable',
  retryPreview: 'Retry logo preview',
  loadingPreview: 'Loading logo preview',
  chooseFile: 'Choose logo',
  upload: 'Upload logo',
  replace: 'Replace logo',
  remove: 'Remove logo',
  keepCurrent: 'Keep logo',
  cancelUpload: 'Cancel upload',
  unavailableForUpload: 'Media unavailable',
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

beforeEach(() => {
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('Media image presentation', () => {
  it('uses contain for logo thumbnail and preview while keeping the original profiles', async () => {
    const variants: string[] = []
    server.use(
      http.post(
        `*/api/media/admin/media/${assetId}/download-link`,
        ({ request }) => {
          variants.push(new URL(request.url).searchParams.get('variant') ?? '')

          return HttpResponse.json({
            url: `https://media.test/${variants.at(-1)}`,
            expiresAt: '2099-01-01T00:00:00Z',
          })
        },
      ),
    )
    const onSet = vi.fn()
    render(
      <TestQueryProvider>
        <>
          <MediaImageThumbnail
            fit="contain"
            assetId={assetId}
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
            savedAssetId={assetId}
            action="KEEP"
            onSet={onSet}
            onRemove={vi.fn()}
            onKeep={vi.fn()}
          />
        </>
      </TestQueryProvider>,
    )
    expect(
      await screen.findByRole('img', { name: 'Logo thumbnail' }),
    ).toHaveClass('object-contain')
    expect(
      await screen.findByRole('img', { name: 'Current brand logo' }),
    ).toHaveClass('object-contain')
    expect(variants).toContain('CATEGORY_THUMBNAIL')
    expect(variants).toContain('CATEGORY_PREVIEW')
  })

  it('keeps Category-style cover available for non-logo callers', async () => {
    server.use(
      http.post(`*/api/media/admin/media/${assetId}/download-link`, () =>
        HttpResponse.json({
          url: 'https://media.test/category',
          expiresAt: '2099-01-01T00:00:00Z',
        }),
      ),
    )
    render(
      <TestQueryProvider>
        <MediaImageThumbnail
          assetId={assetId}
          label="Category"
          alt="Category image"
          unavailable="Unavailable"
          loading="Loading"
          empty="Empty"
          fit="cover"
        />
      </TestQueryProvider>,
    )
    expect(
      await screen.findByRole('img', { name: 'Category image' }),
    ).toHaveClass('object-cover')
  })
})

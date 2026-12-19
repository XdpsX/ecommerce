import { CategoryImageField } from './CategoryImageField'
import i18n from '@/app/i18n'
import { server } from '@/test/server'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const uploadState = vi.hoisted(() => ({
  cancel: vi.fn(),
  resume: vi.fn(),
  pending: true,
  phase: 'preparing',
  recoveryAvailable: false,
}))
vi.mock('@/features/media/hooks/useDirectUpload', () => ({
  useDirectUpload: () => ({
    start: vi.fn(),
    resume: uploadState.resume,
    recoveryAvailable: uploadState.recoveryAvailable,
    cancel: uploadState.cancel,
    pending: uploadState.pending,
    phase: uploadState.phase,
    error: undefined,
    clearError: vi.fn(),
    unavailable: false,
  }),
}))

const savedId = '22222222-2222-4222-8222-222222222222'
const savedImage = {
  id: savedId,
  url: 'https://res.cloudinary.com/demo/image/upload/category.svg',
  thumbnailUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_96,w_96/category.svg',
  previewUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/category.svg',
}

afterEach(() => {
  cleanup()
  server.resetHandlers()
  uploadState.cancel.mockClear()
  uploadState.resume.mockClear()
  uploadState.pending = true
  uploadState.phase = 'preparing'
  uploadState.recoveryAvailable = false
})

beforeEach(async () => {
  await i18n.changeLanguage('en')
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
  )
})

describe('Category image field', () => {
  it('keeps the optional image controls compact and reports the current upload phase', () => {
    uploadState.phase = 'verifying'
    render(
      <CategoryImageField
        action="KEEP"
        onSet={vi.fn()}
        onRemove={vi.fn()}
        onKeep={vi.fn()}
      />,
    )

    expect(screen.getByText('Optional')).toBeInTheDocument()
    expect(screen.getByText('JPEG or PNG · up to 5 MiB')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Verifying image…')
    expect(
      screen.queryByText(/cannot be browsed or selected/i),
    ).not.toBeInTheDocument()
  })

  it('cancels an in-flight replacement when Remove is chosen', async () => {
    const onRemove = vi.fn()
    render(
      <CategoryImageField
        savedAssetId={savedId}
        savedImage={savedImage}
        action="KEEP"
        onSet={vi.fn()}
        onRemove={onRemove}
        onKeep={vi.fn()}
      />,
    )

    await screen.findByRole('img', { name: 'Current category image' })
    screen.getByRole('button', { name: 'Remove image' }).click()

    expect(uploadState.cancel).toHaveBeenCalledOnce()
    expect(onRemove).toHaveBeenCalledOnce()
  })

  it('also invalidates an in-flight replacement when the admin chooses Keep', () => {
    const onKeep = vi.fn()
    const view = render(
      <CategoryImageField
        savedAssetId={savedId}
        action="REMOVE"
        onSet={vi.fn()}
        onRemove={vi.fn()}
        onKeep={onKeep}
      />,
    )
    screen.getByRole('button', { name: 'Keep current image' }).click()
    expect(uploadState.cancel).toHaveBeenCalledOnce()
    expect(onKeep).toHaveBeenCalledOnce()
    view.unmount()
  })

  it('shows a placeholder after the public image fails while retaining the saved reference', () => {
    const onRemove = vi.fn()
    const onKeep = vi.fn()
    render(
      <CategoryImageField
        savedAssetId={savedId}
        savedImage={savedImage}
        action="KEEP"
        onSet={vi.fn()}
        onRemove={onRemove}
        onKeep={onKeep}
      />,
    )
    const image = screen.getByRole('img', {
      name: 'Current category image',
    })
    expect(image).toHaveClass('object-cover')
    fireEvent.error(image)
    expect(screen.getByText('Image preview unavailable')).toBeInTheDocument()
    expect(onRemove).not.toHaveBeenCalled()
    expect(onKeep).not.toHaveBeenCalled()
    expect(
      screen.getByRole('button', { name: 'Remove image' }),
    ).toBeInTheDocument()
  })

  it('offers resume for a known intent without requesting another upload', () => {
    uploadState.pending = false
    uploadState.recoveryAvailable = true
    render(
      <CategoryImageField
        action="KEEP"
        onSet={vi.fn()}
        onRemove={vi.fn()}
        onKeep={vi.fn()}
      />,
    )

    screen.getByRole('button', { name: 'Resume verification' }).click()
    expect(uploadState.resume).toHaveBeenCalledOnce()
  })

  it('uses the saved public preview without requesting Media metadata', () => {
    render(
      <CategoryImageField
        savedAssetId={savedId}
        savedImage={savedImage}
        action="KEEP"
        onSet={vi.fn()}
        onRemove={vi.fn()}
        onKeep={vi.fn()}
      />,
    )

    expect(
      screen.getByRole('img', { name: 'Current category image' }),
    ).toHaveAttribute('src', savedImage.previewUrl)
  })
})

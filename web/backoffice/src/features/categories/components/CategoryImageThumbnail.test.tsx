import { CategoryImageThumbnail } from './CategoryImageThumbnail'
import i18n from '@/app/i18n'
import { server } from '@/test/server'
import { TestQueryProvider } from '@/test/TestQueryProvider'
import { cleanup, render, screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

const assetId = '22222222-2222-4222-8222-222222222222'

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

beforeEach(async () => {
  await i18n.changeLanguage('en')
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
  )
})

describe('CategoryImageThumbnail', () => {
  it('requests the named private thumbnail variant and renders the signed image', async () => {
    let variant: string | null = null
    server.use(
      http.post(
        `*/api/media/admin/media/${assetId}/download-link`,
        ({ request }) => {
          variant = new URL(request.url).searchParams.get('variant')

          return HttpResponse.json({
            url: 'https://api.cloudinary.com/private-thumbnail',
            expiresAt: '2099-01-01T00:00:00Z',
          })
        },
      ),
    )

    render(
      <TestQueryProvider>
        <CategoryImageThumbnail assetId={assetId} />
      </TestQueryProvider>,
    )

    const thumbnail = await screen.findByRole('img', {
      name: 'Category thumbnail',
    })
    expect(thumbnail).toHaveAttribute(
      'src',
      'https://api.cloudinary.com/private-thumbnail',
    )
    expect(thumbnail).toHaveClass('object-cover')
    expect(variant).toBe('CATEGORY_THUMBNAIL')
  })

  it('keeps the fixed placeholder when no image is assigned', () => {
    render(
      <TestQueryProvider>
        <CategoryImageThumbnail />
      </TestQueryProvider>,
    )

    expect(
      screen.getByRole('img', { name: 'No image selected' }),
    ).toBeInTheDocument()
    expect(screen.queryByText('No image selected')).not.toBeInTheDocument()
  })
})

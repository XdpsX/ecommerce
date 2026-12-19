import { BrandFormDialog } from './BrandFormDialog'
import i18n from '@/app/i18n'
import type { Brand } from '@/shared/api/generated/model'
import { renderWithRouter } from '@/test/renderWithRouter'
import { server } from '@/test/server'
import {
  cleanup,
  fireEvent,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const brand: Brand = {
  id: '22222222-2222-4222-8222-222222222222',
  name: 'Acme',
  slug: 'acme',
  description: 'D0',
  logoAssetId: '33333333-3333-4333-8333-333333333333',
  logo: {
    id: '33333333-3333-4333-8333-333333333333',
    url: 'https://res.cloudinary.com/demo/image/upload/logo.svg',
    thumbnailUrl:
      'https://res.cloudinary.com/demo/image/upload/c_limit,h_96,w_96/logo.svg',
    previewUrl:
      'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/logo.svg',
  },
  status: 'INACTIVE',
  visibility: 'PUBLIC',
  effectivelyVisible: false,
  version: 1,
  createdAt: '2026-01-01T00:00:00Z',
  createdBy: 'actor',
  updatedAt: '2026-01-01T00:00:00Z',
  updatedBy: 'actor',
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', {
    configurable: true,
    value: vi.fn(function (this: HTMLDialogElement) {
      this.setAttribute('open', '')
    }),
  })
  Object.defineProperty(HTMLDialogElement.prototype, 'close', {
    configurable: true,
    value: vi.fn(function (this: HTMLDialogElement) {
      this.removeAttribute('open')
    }),
  })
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

describe('BrandFormDialog', () => {
  it('allows editing a brand whose initial backend version is zero', async () => {
    const user = userEvent.setup()
    const initial = { ...brand, logoAssetId: null, version: 0 }
    let body: Record<string, unknown> | undefined
    server.use(
      http.put(
        `*/api/ecommerce/admin/brands/${brand.id}`,
        async ({ request }) => {
          body = (await request.json()) as Record<string, unknown>

          return HttpResponse.json({ ...initial, name: 'Acme zero' })
        },
      ),
    )
    renderWithRouter(
      <BrandFormDialog brand={initial} onClose={vi.fn()} onSaved={vi.fn()} />,
    )

    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Acme zero')
    const save = screen.getByRole('button', { name: 'Save brand' })
    expect(save).toBeEnabled()
    await user.click(save)

    await waitFor(() => expect(body).toMatchObject({ expectedVersion: 0 }))
  })

  it('keeps Status and Visibility option popups inside the native dialog', async () => {
    const user = userEvent.setup()
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    const dialog = screen.getByRole('dialog')

    const status = screen.getByRole('combobox', { name: 'Status' })
    status.focus()
    await user.keyboard('{ArrowDown}')
    expect(
      await within(dialog).findByRole('option', { name: 'Active' }),
    ).toBeVisible()
    expect(dialog.querySelector('[role="listbox"]')).toBeInTheDocument()
    await user.click(within(dialog).getByRole('option', { name: 'Active' }))
    expect(screen.getByRole('combobox', { name: 'Status' })).toHaveTextContent(
      'Active',
    )

    const visibility = screen.getByRole('combobox', { name: 'Visibility' })
    visibility.focus()
    await user.keyboard('{ArrowDown}')
    expect(
      within(dialog).getByRole('option', { name: 'Private' }),
    ).toBeVisible()
    expect(dialog.querySelector('[role="listbox"]')).toBeInTheDocument()
    await user.keyboard('{Escape}')
    expect(dialog).toBeVisible()
    expect(
      within(dialog).queryByRole('option', { name: 'Private' }),
    ).not.toBeInTheDocument()
  })

  it('shows independent Status and Visibility help and a Unicode description count', async () => {
    const user = userEvent.setup()
    renderWithRouter(<BrandFormDialog onClose={vi.fn()} onSaved={vi.fn()} />)

    const dialog = screen.getByRole('dialog')
    const description = screen.getByRole('textbox', { name: 'Description' })
    expect(screen.getByText('0 / 4000 characters')).toBeVisible()

    await user.type(description, 'é🌱')
    expect(screen.getByText('2 / 4000 characters')).toBeVisible()

    await user.click(screen.getByRole('button', { name: 'About brand status' }))
    const statusTooltip = await screen.findByRole('tooltip')
    expect(statusTooltip).toHaveAttribute('data-open')
    expect(statusTooltip).toHaveTextContent(
      'Status indicates whether the brand is active.',
    )
    expect(dialog).toContainElement(statusTooltip)
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    expect(dialog).toBeVisible()

    await user.click(
      screen.getByRole('button', { name: 'About brand visibility' }),
    )
    const visibilityTooltip = await screen.findByRole('tooltip')
    expect(visibilityTooltip).toHaveAttribute('data-open')
    expect(visibilityTooltip).toHaveTextContent(
      'Visibility is independent of status.',
    )
    expect(dialog).toBeVisible()
  })

  it('accepts 3000 emoji and caps pasted descriptions at 4000 code points', () => {
    renderWithRouter(<BrandFormDialog onClose={vi.fn()} onSaved={vi.fn()} />)

    const description = screen.getByRole('textbox', { name: 'Description' })
    const pasted = '🌱'.repeat(3000)
    fireEvent.change(description, { target: { value: pasted } })

    expect(description).toHaveValue(pasted)
    expect(screen.getByText('3000 / 4000 characters')).toBeVisible()

    fireEvent.change(description, { target: { value: '🌱'.repeat(4001) } })
    expect(description).toHaveValue('🌱'.repeat(4000))
    expect(screen.getByText('4000 / 4000 characters')).toBeVisible()
  })

  it('shows help when keyboard focus reaches its trigger', async () => {
    const user = userEvent.setup()
    renderWithRouter(<BrandFormDialog onClose={vi.fn()} onSaved={vi.fn()} />)

    const dialog = screen.getByRole('dialog')
    screen.getByRole('textbox', { name: 'Description' }).focus()
    await user.tab()

    const trigger = screen.getByRole('button', {
      name: 'About brand status',
    })
    expect(trigger).toHaveFocus()
    const tooltip = await screen.findByRole('tooltip')
    expect(tooltip).toHaveAttribute('data-open')
    expect(trigger).toHaveFocus()
    expect(tooltip).toHaveTextContent(
      'Status indicates whether the brand is active.',
    )
    expect(dialog).toBeVisible()
  })

  it('does not dismiss when a pointer gesture starts inside the editor and ends on the backdrop', () => {
    const onClose = vi.fn()
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={onClose} onSaved={vi.fn()} />,
    )

    const dialog = screen.getByRole('dialog')
    fireEvent.pointerDown(screen.getByRole('textbox', { name: 'Name' }))
    fireEvent.click(dialog, { detail: 1 })

    expect(onClose).not.toHaveBeenCalled()

    fireEvent.click(dialog, { detail: 1 })
    expect(onClose).toHaveBeenCalledOnce()
  })

  it('keeps an in-flight slug suggestion out of the submitted create snapshot', async () => {
    const user = userEvent.setup()
    let resolveSuggestion!: (response: Response) => void
    let resolveCreate!: (response: Response) => void
    let suggestionStarted!: () => void
    let createStarted!: () => void
    const suggestionRequest = new Promise<void>((resolve) => {
      suggestionStarted = resolve
    })
    const createRequest = new Promise<void>((resolve) => {
      createStarted = resolve
    })
    const suggestionWait = new Promise<Response>((resolve) => {
      resolveSuggestion = resolve
    })
    const createWait = new Promise<Response>((resolve) => {
      resolveCreate = resolve
    })
    let body: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/brands/slug-suggestion', async () => {
        suggestionStarted()

        return await suggestionWait
      }),
      http.post('*/api/ecommerce/admin/brands', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>
        createStarted()

        return await createWait
      }),
    )
    renderWithRouter(<BrandFormDialog onClose={vi.fn()} onSaved={vi.fn()} />)
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'New Brand')
    await suggestionRequest
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await createRequest
    resolveSuggestion(HttpResponse.json({ slug: 'new-brand' }))
    await waitFor(() => expect(screen.getByLabelText('Slug')).toHaveValue(''))
    expect(body).not.toHaveProperty('slug')
    resolveCreate(
      HttpResponse.json(
        { ...brand, name: 'New Brand', slug: 'new-brand' },
        { status: 201 },
      ),
    )
  })

  it('shows full-PUT differences and resubmits only after explicit latest-version review', async () => {
    const user = userEvent.setup()
    const latest = {
      ...brand,
      description: 'D1',
      logoAssetId: '44444444-4444-4444-8444-444444444444',
      version: 2,
    }
    const bodies: Record<string, unknown>[] = []
    let resolveSuggestion!: (response: Response) => void
    let suggestionStarted!: () => void
    const suggestionRequest = new Promise<void>((resolve) => {
      suggestionStarted = resolve
    })
    const suggestionWait = new Promise<Response>((resolve) => {
      resolveSuggestion = resolve
    })
    server.use(
      http.get('*/api/ecommerce/admin/brands/slug-suggestion', async () => {
        suggestionStarted()

        return await suggestionWait
      }),
      http.put(
        `*/api/ecommerce/admin/brands/${brand.id}`,
        async ({ request }) => {
          bodies.push((await request.json()) as Record<string, unknown>)
          if (bodies.length === 1)
            return HttpResponse.json(
              {
                status: 409,
                code: 'BRAND_VERSION_CONFLICT',
                title: 'Conflict',
                type: 'about:blank',
                detail: 'Conflict',
              },
              { status: 409 },
            )

          return HttpResponse.json(latest)
        },
      ),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
    )
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(
      screen.getByRole('textbox', { name: 'Name' }),
      'Acme updated',
    )
    await user.click(screen.getByRole('button', { name: 'Regenerate slug' }))
    await suggestionRequest
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    expect(
      await screen.findByRole('heading', {
        name: 'Brand changed (latest version 2)',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(/Review the saved values against the original/),
    ).toBeInTheDocument()
    expect(screen.getByText('Original: D0')).toBeInTheDocument()
    expect(screen.getByText('Latest: D1')).toBeInTheDocument()
    expect(
      screen.getByText('Original: 33333333-3333-4333-8333-333333333333'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('Latest: 44444444-4444-4444-8444-444444444444'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('Saving now would replace this latest value.'),
    ).toBeInTheDocument()
    resolveSuggestion(HttpResponse.json({ slug: 'stale-suggestion' }))
    await waitFor(() =>
      expect(screen.getByLabelText('Slug')).toHaveValue('acme'),
    )
    await user.click(screen.getByRole('button', { name: 'Continue editing' }))
    expect(screen.getByLabelText('Name')).toHaveValue('Acme updated')
    await user.clear(screen.getByLabelText('Description'))
    await user.type(screen.getByLabelText('Description'), 'D2')
    await user.click(screen.getByLabelText('Name'))
    await user.keyboard('{Enter}')
    expect(bodies).toHaveLength(1)
    await user.click(
      screen.getByRole('button', { name: 'Review and save as version 2' }),
    )
    await waitFor(() => expect(bodies).toHaveLength(2))
    expect(bodies[1]).toMatchObject({
      expectedVersion: 2,
      description: 'D2',
      logoAction: 'KEEP',
    })
    expect(bodies[1]).not.toHaveProperty('logoAssetId')
  })

  it('uses the reviewed logo for preview and keep/remove controls after loading latest', async () => {
    const user = userEvent.setup()
    let latest: Brand = {
      ...brand,
      description: 'Latest logo',
      logoAssetId: '44444444-4444-4444-8444-444444444444',
      logo: {
        ...brand.logo!,
        id: '44444444-4444-4444-8444-444444444444',
        previewUrl:
          'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/latest.svg',
      },
      version: 2,
      updatedAt: '2026-02-02T00:00:00Z',
    }
    server.use(
      http.put(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(
          {
            status: 409,
            code: 'BRAND_VERSION_CONFLICT',
            title: 'Conflict',
            type: 'about:blank',
            detail: 'Conflict',
          },
          { status: 409 },
        ),
      ),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
    )

    const editNameAndReachConflict = async (initial: Brand) => {
      renderWithRouter(
        <BrandFormDialog brand={initial} onClose={vi.fn()} onSaved={vi.fn()} />,
      )
      await user.clear(screen.getByRole('textbox', { name: 'Name' }))
      await user.type(
        screen.getByRole('textbox', { name: 'Name' }),
        'Acme edit',
      )
      await user.click(screen.getByRole('button', { name: 'Save brand' }))
      await screen.findByRole('heading', {
        name: 'Brand changed (latest version 2)',
      })
    }

    const first = renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Acme edit')
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await screen.findByRole('heading', {
      name: 'Brand changed (latest version 2)',
    })
    const audit = screen.getByRole('heading', {
      name: 'Record history',
    }).parentElement
    expect(audit).toHaveTextContent(
      new Date(latest.updatedAt).toLocaleString('en'),
    )
    await waitFor(() =>
      expect(
        screen.getByRole('img', { name: 'Current brand logo' }),
      ).toHaveAttribute('src', latest.logo!.previewUrl),
    )
    await user.click(
      screen.getByRole('button', { name: 'Discard draft and load latest' }),
    )
    expect(screen.getByRole('button', { name: 'Remove logo' })).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Remove logo' }))
    expect(
      screen.getByRole('button', { name: 'Keep current logo' }),
    ).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Keep current logo' }))
    expect(screen.getByRole('button', { name: 'Remove logo' })).toBeVisible()
    first.unmount()

    latest = { ...latest, name: 'Latest null-start logo' }
    await editNameAndReachConflict({ ...brand, logoAssetId: null })
    await user.click(
      screen.getByRole('button', { name: 'Discard draft and load latest' }),
    )
    expect(screen.getByRole('button', { name: 'Remove logo' })).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Remove logo' }))
    expect(
      screen.getByRole('button', { name: 'Keep current logo' }),
    ).toBeVisible()
  })

  it('keeps the conflict comparison while a logo upload is still pending', async () => {
    const user = userEvent.setup()
    let updateRequests = 0
    let uploadStarted!: () => void
    let releaseUpload!: (response: Response) => void
    const uploadRequest = new Promise<void>((resolve) => {
      uploadStarted = resolve
    })
    const uploadResponse = new Promise<Response>((resolve) => {
      releaseUpload = resolve
    })
    const latest = { ...brand, version: 2, name: 'Latest name' }
    server.use(
      http.put(`*/api/ecommerce/admin/brands/${brand.id}`, () => {
        updateRequests++

        return HttpResponse.json(
          {
            status: 409,
            code: 'BRAND_VERSION_CONFLICT',
            title: 'Conflict',
            type: 'about:blank',
            detail: 'Conflict',
          },
          { status: 409 },
        )
      }),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
      http.post('*/api/media/admin/media/upload-intents', async () => {
        uploadStarted()

        return await uploadResponse
      }),
    )
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Draft name')
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    const review = await screen.findByRole('button', {
      name: 'Review and save as version 2',
    })
    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG logo'),
      new File(['logo'], 'logo.png', { type: 'image/png' }),
    )
    await uploadRequest

    expect(review).toBeDisabled()
    expect(
      screen.getByRole('heading', { name: 'Brand changed (latest version 2)' }),
    ).toBeVisible()
    expect(updateRequests).toBe(1)
    releaseUpload(
      HttpResponse.json(
        {
          items: [
            {
              clientFileId: 'unused',
              intentId: 'pending-upload',
              uploadUrl: 'https://api.cloudinary.com/v1_1/demo/image/upload',
              fields: {
                api_key: 'public',
                signature: 'signed',
                timestamp: '1',
              },
              expiresAt: '2099-01-01T00:15:00Z',
            },
          ],
        },
        { status: 201 },
      ),
    )
  })

  it('keeps the conflict comparison while logo verification is recoverable', async () => {
    const user = userEvent.setup()
    let updateRequests = 0
    const latest = { ...brand, version: 2, name: 'Latest name' }
    server.use(
      http.put(`*/api/ecommerce/admin/brands/${brand.id}`, () => {
        updateRequests++

        return HttpResponse.json(
          {
            status: 409,
            code: 'BRAND_VERSION_CONFLICT',
            title: 'Conflict',
            type: 'about:blank',
            detail: 'Conflict',
          },
          { status: 409 },
        )
      }),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
      http.post(
        '*/api/media/admin/media/upload-intents',
        async ({ request }) => {
          const body = (await request.json()) as {
            files: { clientFileId: string }[]
          }

          return HttpResponse.json(
            {
              items: [
                {
                  clientFileId: body.files[0]!.clientFileId,
                  intentId: 'recoverable-upload',
                  uploadUrl:
                    'https://api.cloudinary.com/v1_1/demo/image/upload',
                  fields: {
                    api_key: 'public',
                    signature: 'signed',
                    timestamp: '1',
                  },
                  expiresAt: '2099-01-01T00:15:00Z',
                },
              ],
            },
            { status: 201 },
          )
        },
      ),
      http.post('https://api.cloudinary.com/v1_1/demo/image/upload', () =>
        HttpResponse.json({}),
      ),
      http.post('*/api/media/admin/media/upload-intents/complete', () =>
        HttpResponse.json({
          items: [{ intentId: 'recoverable-upload', status: 'PENDING' }],
        }),
      ),
      http.post('*/api/media/admin/media/upload-intents/status', () =>
        HttpResponse.json({
          items: [
            {
              intentId: 'recoverable-upload',
              status: 'PENDING',
              errorCode: 'RETRYABLE',
            },
          ],
        }),
      ),
    )
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Draft name')
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    const review = await screen.findByRole('button', {
      name: 'Review and save as version 2',
    })
    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG logo'),
      new File(['logo'], 'logo.png', { type: 'image/png' }),
    )

    expect(
      await screen.findByRole(
        'button',
        { name: 'Resume verification' },
        { timeout: 8000 },
      ),
    ).toBeVisible()
    expect(review).toBeDisabled()
    expect(
      screen.getByRole('heading', { name: 'Brand changed (latest version 2)' }),
    ).toBeVisible()
    expect(updateRequests).toBe(1)
  }, 15000)

  it('ignores a deferred READY upload after discarding the draft and loading latest', async () => {
    const user = userEvent.setup()
    const latest = {
      ...brand,
      description: 'Latest description',
      logoAssetId: '44444444-4444-4444-8444-444444444444',
      version: 2,
    }
    let updateRequests = 0
    let resolveStatus!: (response: Response) => void
    let statusStarted!: () => void
    const statusRequest = new Promise<void>((resolve) => {
      statusStarted = resolve
    })
    const statusResponse = new Promise<Response>((resolve) => {
      resolveStatus = resolve
    })
    let requestBody: Record<string, unknown> | undefined
    server.use(
      http.put(
        `*/api/ecommerce/admin/brands/${brand.id}`,
        async ({ request }) => {
          updateRequests++
          requestBody = (await request.json()) as Record<string, unknown>
          if (updateRequests === 1)
            return HttpResponse.json(
              {
                status: 409,
                code: 'BRAND_VERSION_CONFLICT',
                title: 'Conflict',
                type: 'about:blank',
                detail: 'Conflict',
              },
              { status: 409 },
            )

          return HttpResponse.json({ ...latest, ...requestBody })
        },
      ),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
      http.post(
        '*/api/media/admin/media/upload-intents',
        async ({ request }) => {
          const body = (await request.json()) as {
            files: { clientFileId: string }[]
          }

          return HttpResponse.json(
            {
              items: [
                {
                  clientFileId: body.files[0]!.clientFileId,
                  intentId: 'discarded-logo-upload',
                  uploadUrl:
                    'https://api.cloudinary.com/v1_1/demo/image/upload',
                  fields: {
                    api_key: 'public',
                    signature: 'signed',
                    timestamp: '1',
                  },
                  expiresAt: '2099-01-01T00:15:00Z',
                },
              ],
            },
            { status: 201 },
          )
        },
      ),
      http.post('https://api.cloudinary.com/v1_1/demo/image/upload', () =>
        HttpResponse.json({}),
      ),
      http.post('*/api/media/admin/media/upload-intents/complete', () =>
        HttpResponse.json({
          items: [{ intentId: 'discarded-logo-upload', status: 'PENDING' }],
        }),
      ),
      http.post('*/api/media/admin/media/upload-intents/status', () => {
        statusStarted()

        return statusResponse
      }),
    )
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Draft name')
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await screen.findByRole('heading', {
      name: 'Brand changed (latest version 2)',
    })
    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG logo'),
      new File(['logo'], 'replacement.png', { type: 'image/png' }),
    )
    await statusRequest
    await user.click(
      screen.getByRole('button', { name: 'Discard draft and load latest' }),
    )
    expect(screen.getByRole('button', { name: 'Remove logo' })).toBeVisible()

    await user.clear(screen.getByRole('textbox', { name: 'Description' }))
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Keep latest logo',
    )
    resolveStatus(
      HttpResponse.json({
        items: [
          {
            intentId: 'discarded-logo-upload',
            status: 'READY',
            mediaId: '55555555-5555-4555-8555-555555555555',
          },
        ],
      }),
    )
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await waitFor(() => expect(updateRequests).toBe(2))
    expect(requestBody).toMatchObject({
      expectedVersion: 2,
      description: 'Keep latest logo',
      logoAction: 'KEEP',
    })
    expect(requestBody).not.toHaveProperty('logoAssetId')
  }, 15000)

  it('clears recoverable verification when discarding and loading latest', async () => {
    const user = userEvent.setup()
    const latest = {
      ...brand,
      description: 'Latest description',
      logoAssetId: '44444444-4444-4444-8444-444444444444',
      version: 2,
    }
    let updateRequests = 0
    let requestBody: Record<string, unknown> | undefined
    server.use(
      http.put(
        `*/api/ecommerce/admin/brands/${brand.id}`,
        async ({ request }) => {
          updateRequests++
          requestBody = (await request.json()) as Record<string, unknown>
          if (updateRequests === 1)
            return HttpResponse.json(
              {
                status: 409,
                code: 'BRAND_VERSION_CONFLICT',
                title: 'Conflict',
                type: 'about:blank',
                detail: 'Conflict',
              },
              { status: 409 },
            )

          return HttpResponse.json({ ...latest, ...requestBody })
        },
      ),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(latest),
      ),
      http.post(
        '*/api/media/admin/media/upload-intents',
        async ({ request }) => {
          const body = (await request.json()) as {
            files: { clientFileId: string }[]
          }

          return HttpResponse.json(
            {
              items: [
                {
                  clientFileId: body.files[0]!.clientFileId,
                  intentId: 'recoverable-discarded-upload',
                  uploadUrl:
                    'https://api.cloudinary.com/v1_1/demo/image/upload',
                  fields: {
                    api_key: 'public',
                    signature: 'signed',
                    timestamp: '1',
                  },
                  expiresAt: '2099-01-01T00:15:00Z',
                },
              ],
            },
            { status: 201 },
          )
        },
      ),
      http.post('https://api.cloudinary.com/v1_1/demo/image/upload', () =>
        HttpResponse.json({}),
      ),
      http.post('*/api/media/admin/media/upload-intents/complete', () =>
        HttpResponse.json({
          items: [
            {
              intentId: 'recoverable-discarded-upload',
              status: 'PENDING',
            },
          ],
        }),
      ),
      http.post('*/api/media/admin/media/upload-intents/status', () =>
        HttpResponse.json({
          items: [
            {
              intentId: 'recoverable-discarded-upload',
              status: 'PENDING',
              errorCode: 'RETRYABLE',
            },
          ],
        }),
      ),
    )
    renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Draft name')
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await screen.findByRole('heading', {
      name: 'Brand changed (latest version 2)',
    })
    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG logo'),
      new File(['logo'], 'replacement.png', { type: 'image/png' }),
    )
    expect(
      await screen.findByRole(
        'button',
        { name: 'Resume verification' },
        { timeout: 8000 },
      ),
    ).toBeVisible()

    await user.click(
      screen.getByRole('button', { name: 'Discard draft and load latest' }),
    )
    expect(
      screen.queryByRole('button', { name: 'Resume verification' }),
    ).not.toBeInTheDocument()
    await user.clear(screen.getByRole('textbox', { name: 'Description' }))
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Save despite discarded verification',
    )
    await user.click(screen.getByRole('button', { name: 'Save brand' }))

    await waitFor(() => expect(updateRequests).toBe(2))
    expect(requestBody).toMatchObject({
      expectedVersion: 2,
      description: 'Save despite discarded verification',
      logoAction: 'KEEP',
    })
    expect(requestBody).not.toHaveProperty('logoAssetId')
  }, 15000)

  it('does not call an old editor callback when its pending save resolves after unmount', async () => {
    const user = userEvent.setup()
    let resolveUpdate!: (response: Response) => void
    let updateStarted!: () => void
    const updateRequest = new Promise<void>((resolve) => {
      updateStarted = resolve
    })
    const updateWait = new Promise<Response>((resolve) => {
      resolveUpdate = resolve
    })
    const onSaved = vi.fn()
    server.use(
      http.put(`*/api/ecommerce/admin/brands/${brand.id}`, async () => {
        updateStarted()

        return await updateWait
      }),
    )
    const view = renderWithRouter(
      <BrandFormDialog brand={brand} onClose={vi.fn()} onSaved={onSaved} />,
    )
    await user.clear(screen.getByRole('textbox', { name: 'Name' }))
    await user.type(
      screen.getByRole('textbox', { name: 'Name' }),
      'Acme delayed',
    )
    await user.click(screen.getByRole('button', { name: 'Save brand' }))
    await updateRequest

    view.unmount()
    renderWithRouter(
      <BrandFormDialog
        brand={{ ...brand, id: '55555555-5555-4555-8555-555555555555' }}
        onClose={vi.fn()}
        onSaved={onSaved}
      />,
    )
    resolveUpdate(HttpResponse.json({ ...brand, name: 'Acme delayed' }))
    await waitFor(() => expect(onSaved).not.toHaveBeenCalled())
    expect(screen.getByRole('heading', { name: 'Edit brand' })).toBeVisible()
  })
})

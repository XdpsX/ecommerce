import { CategoryFormDialog } from './CategoryFormDialog'
import i18n from '@/app/i18n'
import { SessionContext } from '@/features/auth/session'
import type { TreeNode } from '@/shared/api/generated/model'
import { renderWithRouter, testSession } from '@/test/renderWithRouter'
import { server } from '@/test/server'
import { TestQueryProvider } from '@/test/TestQueryProvider'
import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
} from '@tanstack/react-router'
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const categoryId = '11111111-1111-4111-8111-111111111111'
const mediaId = '22222222-2222-4222-8222-222222222222'
const latestMediaId = '33333333-3333-4333-8333-333333333333'

function treeNode(
  id: string,
  name: string,
  parentId: string | null,
  depth: number,
): TreeNode {
  return {
    category: {
      id,
      name,
      parentId,
      slug: name.toLowerCase().replaceAll(' ', '-'),
      description: null,
      imageAssetId: null,
      status: 'INACTIVE',
      visibility: 'PRIVATE',
      displayOrder: 0,
      version: 1,
      structureRevision: 1,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: categoryId,
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: categoryId,
      effectivelyVisible: false,
      breadcrumb: [name],
    },
    depth,
    effectivelyVisible: false,
  }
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
    http.get('*/api/ecommerce/admin/categories/slug-suggestion', () =>
      HttpResponse.json({ slug: 'suggested-category' }),
    ),
    http.get('*/api/ecommerce/admin/categories/parent-candidates', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.unstubAllEnvs()
})

describe('CategoryFormDialog', () => {
  it('keeps the form draft open when the nested file picker is canceled', async () => {
    const user = userEvent.setup()
    const onClose = vi.fn()
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={onClose} onSaved={vi.fn()} />,
    )
    const name = screen.getByRole('textbox', { name: 'Name' })
    await user.type(name, 'Draft')
    const fileInput = screen.getByLabelText('Choose a JPEG or PNG image')

    fireEvent(fileInput, new Event('cancel', { bubbles: true }))

    expect(
      screen.getByRole('dialog', { name: 'Create category' }),
    ).toBeVisible()
    expect(name).toHaveValue('Draft')
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('keeps required markers aligned with validation and help is non-submitting', async () => {
    const user = userEvent.setup()
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    const name = screen.getByRole('textbox', { name: 'Name' })
    expect(name).toBeRequired()
    expect(name.parentElement).toHaveTextContent('*')

    const status = screen.getByLabelText('Status')
    const help = screen.getByRole('button', { name: 'Show help for Status' })
    expect(help).toHaveAttribute('type', 'button')
    await user.click(help)
    expect(status).toHaveTextContent('Inactive')
    const dialog = screen.getByRole('dialog', { name: 'Create category' })
    expect(dialog).toBeVisible()
    expect(dialog).toContainElement(screen.getByRole('tooltip'))
    expect(status).toHaveTextContent('Inactive')

    await user.click(
      screen.getByRole('button', { name: 'Show help for Visibility' }),
    )
    expect(dialog).toContainElement(screen.getByRole('tooltip'))
  })

  it('counts and caps descriptions by Unicode code point', () => {
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    const description = screen.getByRole('textbox', { name: 'Description' })

    fireEvent.change(description, { target: { value: '😀'.repeat(3000) } })
    expect(description).toHaveValue('😀'.repeat(3000))
    expect(screen.getByText('3000 / 4000 characters')).toBeVisible()

    fireEvent.change(description, { target: { value: '😀'.repeat(4001) } })
    expect(description).toHaveValue('😀'.repeat(4000))
    expect(screen.getByText('4000 / 4000 characters')).toBeVisible()
  })

  it('preserves configured visibility while an inactive category is disabled', async () => {
    const user = userEvent.setup()
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    const status = screen.getByLabelText('Status')
    const visibility = screen.getByLabelText('Visibility')

    expect(status).toHaveTextContent('Inactive')
    expect(visibility).toBeDisabled()
    expect(visibility).toHaveTextContent('Private')
    expect(
      screen.queryByText(/visibility is preserved/i),
    ).not.toBeInTheDocument()

    await selectFieldOption(user, status, 'Active')
    await selectFieldOption(user, visibility, 'Public')
    await selectFieldOption(user, status, 'Inactive')

    expect(visibility).toBeDisabled()
    expect(visibility).toHaveTextContent('Public')
  })

  it('asks before closing a dirty draft and keeps it when dismissal is canceled', async () => {
    const user = userEvent.setup()
    const onClose = vi.fn()
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={onClose} onSaved={vi.fn()} />,
    )
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Draft')
    await user.click(screen.getByRole('button', { name: 'Close' }))
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Keep editing' })).toHaveFocus()
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Draft')
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Close' })).toHaveFocus(),
    )
    expect(onClose).not.toHaveBeenCalled()

    const dialog = screen.getByRole('dialog')
    fireEvent.pointerDown(dialog)
    fireEvent.pointerUp(dialog)
    fireEvent.click(dialog)
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Discard changes' }))
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce())
  })

  it('guards a recoverable image intent and ignores a late READY result after discard', async () => {
    const user = userEvent.setup()
    const onClose = vi.fn()
    const onSaved = vi.fn()
    let statusCalls = 0
    let completeCalls = 0
    let finishLateStatus!: (response: Response) => void
    let createCalls = 0
    let deleteRequests = 0
    let categoryUpdateRequests = 0
    const intentIds: string[] = []
    server.use(
      http.post(
        '*/api/media/admin/media/upload-intents',
        async ({ request }) => {
          createCalls++
          const body = (await request.json()) as {
            files: { clientFileId: string }[]
          }
          const intentId = 'recoverable-intent'
          intentIds.push(intentId)

          return HttpResponse.json(
            {
              items: [
                {
                  clientFileId: body.files[0]!.clientFileId,
                  intentId,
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
      http.post('*/api/media/admin/media/upload-intents/complete', () => {
        completeCalls++

        return HttpResponse.json({
          items: [{ intentId: 'recoverable-intent', status: 'PENDING' }],
        })
      }),
      http.post('*/api/media/admin/media/upload-intents/status', async () => {
        statusCalls++
        if (statusCalls > 5)
          return await new Promise<Response>((resolve) => {
            finishLateStatus = resolve
          })

        return HttpResponse.json({
          items: [{ intentId: 'recoverable-intent', status: 'PENDING' }],
        })
      }),
      http.delete('*/api/media/admin/media/*', () => {
        deleteRequests++

        return new HttpResponse(null, { status: 204 })
      }),
      http.put('*/api/ecommerce/admin/categories/*', () => {
        categoryUpdateRequests++

        return HttpResponse.json({ id: categoryId })
      }),
    )
    function FormHost() {
      const [open, setOpen] = useState(true)

      return open ? (
        <CategoryFormDialog
          nodes={[]}
          onClose={() => {
            onClose()
            setOpen(false)
          }}
          onSaved={onSaved}
        />
      ) : null
    }
    const rootRoute = createRootRoute({ component: Outlet })
    const formRoute = createRoute({
      getParentRoute: () => rootRoute,
      path: '/categories',
      component: FormHost,
    })
    const otherRoute = createRoute({
      getParentRoute: () => rootRoute,
      path: '/other',
      component: () => <p>Other route</p>,
    })
    const router = createRouter({
      routeTree: rootRoute.addChildren([formRoute, otherRoute]),
      history: createMemoryHistory({ initialEntries: ['/categories'] }),
    })
    render(
      <SessionContext.Provider value={testSession}>
        <RouterProvider router={router} />
      </SessionContext.Provider>,
      { wrapper: TestQueryProvider },
    )

    await user.upload(
      await screen.findByLabelText('Choose a JPEG or PNG image'),
      new File(['image'], 'category.png', { type: 'image/png' }),
    )
    const resume = await screen.findByRole(
      'button',
      { name: 'Resume verification' },
      { timeout: 8000 },
    )
    expect(intentIds).toEqual(['recoverable-intent'])
    const unload = new Event('beforeunload', { cancelable: true })
    fireEvent(window, unload)
    expect(unload.defaultPrevented).toBe(true)

    act(() => {
      void router.navigate({ to: '/other' } as never)
    })
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'Image verification can still be resumed.',
    )
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    expect(screen.getByRole('button', { name: 'Resume verification' })).toBe(
      resume,
    )

    await user.click(screen.getByRole('button', { name: 'Close' }))
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'Image verification can still be resumed.',
    )
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    expect(screen.getByRole('button', { name: 'Resume verification' })).toBe(
      resume,
    )

    await user.click(resume)
    await waitFor(() => expect(finishLateStatus).toBeDefined())
    await user.click(screen.getByRole('button', { name: 'Close' }))
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'An image upload or verification is still in progress.',
    )
    await user.click(screen.getByRole('button', { name: 'Discard changes' }))
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce())
    finishLateStatus(
      HttpResponse.json({
        items: [
          {
            intentId: 'recoverable-intent',
            status: 'READY',
            mediaId: latestMediaId,
          },
        ],
      }),
    )
    await waitFor(() =>
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
    )

    expect(createCalls).toBe(1)
    expect(completeCalls).toBe(2)
    expect(deleteRequests).toBe(0)
    expect(categoryUpdateRequests).toBe(0)
    expect(onSaved).not.toHaveBeenCalled()
  }, 30_000)

  it('freezes page scrolling while open and restores prior styles on unmount', () => {
    document.body.style.overflow = 'clip'
    document.documentElement.style.overflow = 'auto'
    const view = renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />,
    )

    expect(document.body.style.overflow).toBe('hidden')
    expect(document.documentElement.style.overflow).toBe('hidden')
    view.unmount()
    expect(document.body.style.overflow).toBe('clip')
    expect(document.documentElement.style.overflow).toBe('auto')
    document.body.style.overflow = ''
    document.documentElement.style.overflow = ''
  })

  it('keeps image upload available without frontend configuration and creates metadata independently', async () => {
    const user = userEvent.setup()
    const onSaved = vi.fn()
    let createBody: Record<string, unknown> | undefined
    server.use(
      http.get(
        '*/api/ecommerce/admin/categories/slug-suggestion',
        ({ request }) => {
          expect(new URL(request.url).searchParams.get('name')).toBe(
            'Audio Systems',
          )

          return HttpResponse.json({ slug: 'audio-systems' })
        },
      ),
      http.post('*/api/ecommerce/admin/categories', async ({ request }) => {
        createBody = (await request.json()) as Record<string, unknown>

        return HttpResponse.json({ id: categoryId }, { status: 201 })
      }),
    )
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={onSaved} />,
    )

    await user.type(
      screen.getByRole('textbox', { name: 'Name' }),
      'Audio Systems',
    )
    expect(await screen.findByDisplayValue('audio-systems')).toBeInTheDocument()
    expect(screen.getByLabelText('Choose a JPEG or PNG image')).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Upload image' })).toBeEnabled()
    expect(
      screen.queryByText(/Direct image upload is disabled/),
    ).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Save category' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalledOnce())
    expect(createBody).toMatchObject({
      name: 'Audio Systems',
      slug: 'audio-systems',
      status: 'INACTIVE',
      visibility: 'PRIVATE',
      parentId: null,
    })
    expect(createBody).not.toHaveProperty('imageAssetId')
  })

  it('recovers from a disabled Media response without losing the Category draft', async () => {
    const user = userEvent.setup()
    const onSaved = vi.fn()
    let createBody: Record<string, unknown> | undefined
    server.use(
      http.post('*/api/media/admin/media/upload-intents', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Unavailable',
            status: 503,
            detail: 'Direct upload is not available.',
            code: 'UNAVAILABLE',
          },
          { status: 503 },
        ),
      ),
      http.post('*/api/ecommerce/admin/categories', async ({ request }) => {
        createBody = (await request.json()) as Record<string, unknown>

        return HttpResponse.json({ id: categoryId }, { status: 201 })
      }),
    )
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={onSaved} />,
    )

    const name = screen.getByRole('textbox', { name: 'Name' })
    await user.type(name, 'Audio Systems')
    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG image'),
      new File(['image'], 'audio.png', { type: 'image/png' }),
    )
    expect(
      await screen.findByText(
        'Media is unavailable. You can still save category details without changing the image.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByRole('alert')).toBeInTheDocument()
    await user.click(
      screen.getByRole('button', { name: 'Clear failed upload' }),
    )
    expect(name).toHaveValue('Audio Systems')
    expect(screen.getByLabelText('Choose a JPEG or PNG image')).toBeEnabled()

    await user.click(screen.getByRole('button', { name: 'Save category' }))
    await waitFor(() => expect(onSaved).toHaveBeenCalledOnce())
    expect(createBody).toMatchObject({ name: 'Audio Systems', parentId: null })
    expect(createBody).not.toHaveProperty('imageAssetId')
  })

  it('keeps a manual slug when an older suggestion response arrives later', async () => {
    const user = userEvent.setup()
    let resolveSuggestion!: (response: Response) => void
    let suggestionRequested = false
    let createBody: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/categories/slug-suggestion', async () => {
        suggestionRequested = true

        return await new Promise<Response>((resolve) => {
          resolveSuggestion = resolve
        })
      }),
      http.post('*/api/ecommerce/admin/categories', async ({ request }) => {
        createBody = (await request.json()) as Record<string, unknown>

        return HttpResponse.json({ id: categoryId }, { status: 201 })
      }),
    )
    renderWithRouter(
      <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />,
    )
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Audio')
    await waitFor(() => expect(suggestionRequested).toBe(true))
    await user.type(
      screen.getByRole('textbox', { name: /Slug/ }),
      'manual-audio',
    )
    resolveSuggestion(HttpResponse.json({ slug: 'older-suggestion' }))

    expect(await screen.findByDisplayValue('manual-audio')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Save category' }))
    await waitFor(() =>
      expect(createBody).toMatchObject({ slug: 'manual-audio' }),
    )
  })

  it('preserves an existing image reference when saving metadata only', async () => {
    const user = userEvent.setup()
    const onSaved = vi.fn()
    let updateBody: Record<string, unknown> | undefined
    server.use(
      http.post(`*/api/media/admin/media/${mediaId}/download-link`, () =>
        HttpResponse.json({
          url: 'https://res.cloudinary.com/example/private/image.png',
          expiresAt: '2099-01-01T00:00:00Z',
        }),
      ),
      http.put(
        `*/api/ecommerce/admin/categories/${categoryId}`,
        async ({ request }) => {
          updateBody = (await request.json()) as Record<string, unknown>

          return HttpResponse.json({ id: categoryId })
        },
      ),
    )
    renderWithRouter(
      <CategoryFormDialog
        category={{
          id: categoryId,
          parentId: null,
          name: 'Audio',
          slug: 'audio',
          description: null,
          imageAssetId: mediaId,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 3,
          structureRevision: 5,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-01-01T00:00:00Z',
          updatedBy: categoryId,
          effectivelyVisible: true,
          breadcrumb: ['Audio'],
        }}
        nodes={[]}
        onClose={vi.fn()}
        onSaved={onSaved}
      />,
    )

    expect(
      await screen.findByRole('img', { name: 'Current category image' }),
    ).toHaveAttribute(
      'src',
      'https://res.cloudinary.com/example/private/image.png',
    )
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'New description',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalledOnce())
    expect(updateBody).toMatchObject({
      imageAction: 'KEEP',
      expectedVersion: 3,
      description: 'New description',
    })
    expect(updateBody).not.toHaveProperty('imageAssetId')
  })

  it('adopts the latest version, image and audit baseline after a conflict reload', async () => {
    const user = userEvent.setup()
    const onSaved = vi.fn()
    let updateBody: Record<string, unknown> | undefined
    server.use(
      http.post(`*/api/media/admin/media/${mediaId}/download-link`, () =>
        HttpResponse.json({
          url: 'https://res.cloudinary.com/example/v4.png',
          expiresAt: '2099-01-01T00:00:00Z',
        }),
      ),
      http.put(
        `*/api/ecommerce/admin/categories/${categoryId}`,
        async ({ request }) => {
          updateBody = (await request.json()) as Record<string, unknown>
          if (updateBody.expectedVersion === 3)
            return HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Conflict',
                code: 'CATEGORY_VERSION_CONFLICT',
              },
              { status: 409 },
            )

          return HttpResponse.json({ id: categoryId })
        },
      ),
      http.get(`*/api/ecommerce/admin/categories/${categoryId}`, () =>
        HttpResponse.json({
          id: categoryId,
          parentId: null,
          name: 'Audio v4',
          slug: 'audio-v4',
          description: null,
          imageAssetId: mediaId,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 4,
          structureRevision: 6,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-02-01T00:00:00Z',
          updatedBy: 'latest-admin',
          effectivelyVisible: true,
          breadcrumb: ['Audio v4'],
        }),
      ),
    )
    renderWithRouter(
      <CategoryFormDialog
        category={{
          id: categoryId,
          parentId: null,
          name: 'Audio',
          slug: 'audio',
          description: null,
          imageAssetId: null,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 3,
          structureRevision: 5,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-01-01T00:00:00Z',
          updatedBy: categoryId,
          effectivelyVisible: true,
          breadcrumb: ['Audio'],
        }}
        nodes={[]}
        onClose={vi.fn()}
        onSaved={onSaved}
      />,
    )

    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Draft',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))
    await screen.findByText(/Latest saved version: Audio v4/)
    expect(screen.getByRole('textbox', { name: 'Description' })).toHaveValue(
      'Draft',
    )
    expect(
      screen.getByText(/Changed since your draft: Name, Slug, Image/),
    ).toBeInTheDocument()
    await user.click(
      screen.getByRole('button', { name: 'Reload latest values' }),
    )
    expect(screen.getByText('latest-admin')).toBeInTheDocument()
    expect(
      await screen.findByRole('img', { name: 'Current category image' }),
    ).toHaveAttribute('src', 'https://res.cloudinary.com/example/v4.png')
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Reviewed',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalledOnce())
    expect(updateBody).toMatchObject({
      expectedVersion: 4,
      description: 'Reviewed',
    })
  })

  it('invalidates a pending replacement when reloading the latest category after conflict', async () => {
    const user = userEvent.setup()
    let finishInspection!: (response: Response) => void
    let updateBody: Record<string, unknown> | undefined
    let deleteRequests = 0
    server.use(
      http.post('*/api/media/admin/media/:id/download-link', ({ params }) =>
        HttpResponse.json({
          url: `https://res.cloudinary.com/example/${String(params.id)}.png`,
          expiresAt: '2099-01-01T00:00:00Z',
        }),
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
                  intentId: 'intent-old-draft',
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
      http.post(
        '*/api/media/admin/media/upload-intents/complete',
        async () =>
          await new Promise<Response>((resolve) => {
            finishInspection = resolve
          }),
      ),
      http.put(
        `*/api/ecommerce/admin/categories/${categoryId}`,
        async ({ request }) => {
          updateBody = (await request.json()) as Record<string, unknown>
          if (updateBody.expectedVersion === 3)
            return HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Conflict',
                code: 'CATEGORY_VERSION_CONFLICT',
              },
              { status: 409 },
            )

          return HttpResponse.json({ id: categoryId })
        },
      ),
      http.get(`*/api/ecommerce/admin/categories/${categoryId}`, () =>
        HttpResponse.json({
          id: categoryId,
          parentId: null,
          name: 'Audio v4',
          slug: 'audio-v4',
          description: null,
          imageAssetId: latestMediaId,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 4,
          structureRevision: 6,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-02-01T00:00:00Z',
          updatedBy: 'latest-admin',
          effectivelyVisible: true,
          breadcrumb: ['Audio v4'],
        }),
      ),
      http.delete('*/api/media/admin/media/*', () => {
        deleteRequests++

        return new HttpResponse(null, { status: 204 })
      }),
    )
    renderWithRouter(
      <CategoryFormDialog
        category={{
          id: categoryId,
          parentId: null,
          name: 'Audio',
          slug: 'audio',
          description: null,
          imageAssetId: mediaId,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 3,
          structureRevision: 5,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-01-01T00:00:00Z',
          updatedBy: categoryId,
          effectivelyVisible: true,
          breadcrumb: ['Audio'],
        }}
        nodes={[]}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )

    await user.upload(
      screen.getByLabelText('Choose a JPEG or PNG image'),
      new File(['replacement'], 'replacement.png', { type: 'image/png' }),
    )
    await waitFor(() => expect(finishInspection).toBeDefined())
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Draft',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))
    await screen.findByText(/Latest saved version: Audio v4/)
    await user.click(
      screen.getByRole('button', { name: 'Reload latest values' }),
    )
    expect(
      await screen.findByRole('img', { name: 'Current category image' }),
    ).toHaveAttribute(
      'src',
      `https://res.cloudinary.com/example/${latestMediaId}.png`,
    )

    finishInspection(
      HttpResponse.json({
        items: [
          {
            intentId: 'intent-old-draft',
            status: 'READY',
            mediaId: '44444444-4444-4444-8444-444444444444',
          },
        ],
      }),
    )
    await user.type(
      screen.getByRole('textbox', { name: 'Description' }),
      'Reviewed',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    await waitFor(() =>
      expect(updateBody).toMatchObject({
        expectedVersion: 4,
        imageAction: 'KEEP',
        description: 'Reviewed',
      }),
    )
    expect(updateBody).not.toHaveProperty('imageAssetId')
    expect(deleteRequests).toBe(0)
  })

  it('distinguishes duplicate parent names by breadcrumb and excludes parents at max depth', async () => {
    const user = userEvent.setup()
    server.use(
      http.get(
        '*/api/ecommerce/admin/categories/parent-candidates',
        ({ request }) => {
          const query = new URL(request.url).searchParams.get('q')

          return HttpResponse.json({
            content:
              query === 'Electronics'
                ? [
                    {
                      id: 'c',
                      name: 'Accessories',
                      breadcrumb: ['Electronics', 'Accessories'],
                      depth: 2,
                      version: 1,
                    },
                  ]
                : [],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 20,
          })
        },
      ),
    )
    renderWithRouter(<CategoryFormDialog onClose={vi.fn()} onSaved={vi.fn()} />)

    const trigger = screen.getByRole('combobox', { name: 'Parent category' })
    trigger.focus()
    await user.keyboard('{ArrowDown}')
    await user.type(
      screen.getByRole('combobox', { name: 'Search parent categories' }),
      'Electronics',
    )
    await waitFor(() =>
      expect(
        within(screen.getByRole('listbox')).getAllByRole('option'),
      ).toHaveLength(2),
    )
    const options = within(screen.getByRole('listbox'))
      .getAllByRole('option')
      .map((option) => option.textContent)
    expect(options).toContain('Electronics / Accessories')
    expect(options).not.toContain('Home / Accessories')
    expect(options).not.toContain('Too deep')
  })

  it('opens the Parent picker from the keyboard and can reopen after selection search', async () => {
    const user = userEvent.setup()
    renderWithRouter(
      <CategoryFormDialog
        nodes={[
          treeNode('a', 'Electronics', null, 1),
          treeNode('b', 'Home', null, 1),
        ]}
        maxDepth={3}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )
    const trigger = screen.getByRole('combobox', { name: 'Parent category' })
    trigger.focus()
    await user.keyboard('{ArrowDown}')
    expect(await screen.findByRole('listbox')).toBeInTheDocument()
    await user.keyboard('{Escape}')
    await waitFor(() =>
      expect(screen.queryByRole('listbox')).not.toBeInTheDocument(),
    )
    await user.keyboard('{ArrowDown}')
    expect(await screen.findByRole('listbox')).toBeInTheDocument()
  })

  it('shows audit actor IDs when no display name is available', () => {
    const otherActorId = '99999999-9999-4999-8999-999999999999'
    renderWithRouter(
      <CategoryFormDialog
        category={{
          ...treeNode(categoryId, 'Audio', null, 1).category,
          createdBy: otherActorId,
          updatedBy: otherActorId,
        }}
        nodes={[]}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )
    expect(screen.getAllByText(otherActorId)).toHaveLength(2)
  })

  it('searches and selects a parent while keeping the root sentinel out of the request', async () => {
    const user = userEvent.setup()
    let createBody: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/categories/parent-candidates', () =>
        HttpResponse.json({
          content: [
            {
              id: 'parent-id',
              name: 'Electronics',
              breadcrumb: ['Electronics'],
              depth: 1,
              version: 1,
            },
          ],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 20,
        }),
      ),
      http.post('*/api/ecommerce/admin/categories', async ({ request }) => {
        createBody = (await request.json()) as Record<string, unknown>

        return HttpResponse.json({ id: categoryId }, { status: 201 })
      }),
    )
    renderWithRouter(
      <CategoryFormDialog
        nodes={[treeNode('parent-id', 'Electronics', null, 1)]}
        maxDepth={3}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )

    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Audio')
    const trigger = screen.getByRole('combobox', { name: 'Parent category' })
    trigger.focus()
    await user.keyboard('{ArrowDown}')
    await user.type(
      screen.getByRole('combobox', { name: 'Search parent categories' }),
      'Electronics',
    )
    await user.click(
      await within(screen.getByRole('listbox')).findByRole('option', {
        name: 'Electronics',
      }),
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    await waitFor(() =>
      expect(createBody).toMatchObject({ parentId: 'parent-id' }),
    )
    expect(createBody?.parentId).not.toBe('__category_root__')
  })

  it('maps a server depth rejection to the parent field and keeps the draft', async () => {
    const user = userEvent.setup()
    server.use(
      http.post('*/api/ecommerce/admin/categories', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Depth exceeded',
            status: 400,
            detail: 'Depth exceeded',
            code: 'CATEGORY_DEPTH_EXCEEDED',
          },
          { status: 400 },
        ),
      ),
    )
    renderWithRouter(
      <CategoryFormDialog
        nodes={[]}
        maxDepth={1}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )
    const name = screen.getByRole('textbox', { name: 'Name' })
    await user.type(name, 'Draft category')
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    expect(
      await screen.findByText(
        'That destination would exceed the maximum category depth.',
      ),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('combobox', { name: 'Parent category' }),
    ).toHaveFocus()
    expect(name).toHaveValue('Draft category')
  })

  it('keeps the draft visible when the update session expires', async () => {
    const user = userEvent.setup()
    server.use(
      http.put(`*/api/ecommerce/admin/categories/${categoryId}`, () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Unauthorized',
            status: 401,
            detail: 'Session expired',
            code: 'UNAUTHENTICATED',
          },
          { status: 401 },
        ),
      ),
    )
    renderWithRouter(
      <CategoryFormDialog
        category={{
          id: categoryId,
          parentId: null,
          name: 'Audio',
          slug: 'audio',
          description: null,
          imageAssetId: null,
          status: 'ACTIVE',
          visibility: 'PUBLIC',
          displayOrder: 0,
          version: 3,
          structureRevision: 5,
          createdAt: '2026-01-01T00:00:00Z',
          createdBy: categoryId,
          updatedAt: '2026-01-01T00:00:00Z',
          updatedBy: categoryId,
          effectivelyVisible: true,
          breadcrumb: ['Audio'],
        }}
        nodes={[]}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    )
    const description = screen.getByRole('textbox', { name: 'Description' })
    await user.type(description, 'Keep this draft')
    await user.click(screen.getByRole('button', { name: 'Save category' }))

    expect(
      await screen.findByText(
        'Your session expired. Sign in again; this form will not submit automatically.',
      ),
    ).toBeInTheDocument()
    expect(description).toHaveValue('Keep this draft')
  })
})
import { selectFieldOption } from '@/test/selectFieldOption'

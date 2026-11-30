import { CategoryStructurePage } from './CategoryStructurePage'
import i18n from '@/app/i18n'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
} from '@tanstack/react-router'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const ids = ['a', 'b', 'x'].map(
  (id) =>
    `${id.repeat(8)}-${id.repeat(4)}-4${id.repeat(3)}-8${id.repeat(3)}-${id.repeat(12)}`,
)

function node(id: string, name: string, displayOrder: number, visible = true) {
  return {
    category: {
      id,
      parentId: null,
      name,
      slug: name.toLowerCase(),
      description: null,
      imageAssetId: null,
      status: visible ? 'ACTIVE' : 'INACTIVE',
      visibility: visible ? 'PUBLIC' : 'PRIVATE',
      displayOrder,
      version: 1,
      structureRevision: 1,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: ids[0],
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: ids[0],
      effectivelyVisible: visible,
    },
    depth: 1,
    effectivelyVisible: visible,
  }
}

function renderPage() {
  const rootRoute = createRootRoute({ component: Outlet })
  const structureRoute = createRoute({
    getParentRoute: () => rootRoute,
    path: '/',
    component: CategoryStructurePage,
  })
  const router = createRouter({
    routeTree: rootRoute.addChildren([structureRoute]),
    history: createMemoryHistory({ initialEntries: ['/'] }),
  })
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })

  return render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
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
    http.get('*/api/ecommerce/admin/categories/structure', () =>
      HttpResponse.json({
        structureRevision: 12,
        maxDepth: 8,
        categories: [
          node(ids[0]!, 'A', 0),
          node(ids[2]!, 'Hidden X', 1, false),
          node(ids[1]!, 'B', 2),
        ],
      }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('CategoryStructurePage', () => {
  it('keeps the selected projection in edit and submits one changed-only batch', async () => {
    const user = userEvent.setup()
    let payload: Record<string, unknown> | undefined
    server.use(
      http.put(
        '*/api/ecommerce/admin/categories/structure',
        async ({ request }) => {
          payload = (await request.json()) as Record<string, unknown>

          return HttpResponse.json({
            structureRevision: 13,
            maxDepth: 8,
            categories: [
              node(ids[1]!, 'B', 0),
              node(ids[2]!, 'Hidden X', 1, false),
              node(ids[0]!, 'A', 2),
            ],
          })
        },
      ),
    )
    renderPage()

    await screen.findByRole('heading', { name: 'Category structure' })
    await user.selectOptions(
      screen.getByLabelText('Show'),
      'EFFECTIVELY_VISIBLE',
    )
    expect(screen.queryByText('Hidden X')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    await user.click(screen.getByRole('button', { name: 'Move B up' }))
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeEnabled()
    await user.click(screen.getByRole('button', { name: 'Save changes' }))

    await waitFor(() => expect(payload).toBeDefined())
    expect(payload).toMatchObject({
      expectedStructureRevision: 12,
      projection: 'EFFECTIVELY_VISIBLE',
      moves: [],
      orders: [{ parentId: null, orderedIds: [ids[1], ids[0]] }],
    })
    expect(JSON.stringify(payload)).not.toContain(ids[2])
  })

  it('discards a draft without sending a write', async () => {
    const user = userEvent.setup()
    let writes = 0
    server.use(
      http.put('*/api/ecommerce/admin/categories/structure', () => {
        writes++

        return HttpResponse.json({
          structureRevision: 2,
          maxDepth: 8,
          categories: [],
        })
      }),
    )
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    await user.click(screen.getByRole('button', { name: 'Move B up' }))
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByText('Hidden X')).toBeInTheDocument()
    expect(writes).toBe(0)
  })
})

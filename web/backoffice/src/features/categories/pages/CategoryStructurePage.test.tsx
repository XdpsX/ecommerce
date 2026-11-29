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

const ids = ['a', 'b', 'c'].map(
  (id) =>
    `${id.repeat(8)}-${id.repeat(4)}-4${id.repeat(3)}-8${id.repeat(3)}-${id.repeat(12)}`,
)

function node(id: string, name: string, displayOrder: number) {
  return {
    category: {
      id,
      parentId: null,
      name,
      slug: name.toLowerCase(),
      description: null,
      imageAssetId: null,
      status: 'ACTIVE',
      visibility: 'PUBLIC',
      displayOrder,
      version: 1,
      structureRevision: 1,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: ids[0],
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: ids[0],
      effectivelyVisible: true,
    },
    depth: 1,
    effectivelyVisible: true,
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
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('CategoryStructurePage', () => {
  it('does not reuse a stale reorder revision and requires an explicit rebuild', async () => {
    const user = userEvent.setup()
    const payloads: Record<string, unknown>[] = []
    let reads = 0
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () => {
        reads++
        const categories =
          reads === 1
            ? [
                node(ids[0]!, 'A', 0),
                node(ids[1]!, 'B', 1),
                node(ids[2]!, 'C', 2),
              ]
            : [
                node(ids[2]!, 'C', 0),
                node(ids[0]!, 'A', 1),
                node(ids[1]!, 'B', 2),
              ]

        return HttpResponse.json({
          structureRevision: reads === 1 ? 10 : 11,
          maxDepth: 8,
          categories,
        })
      }),
      http.put(
        '*/api/ecommerce/admin/categories/sibling-order',
        async ({ request }) => {
          payloads.push((await request.json()) as Record<string, unknown>)
          if (payloads.length === 1)
            return HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Conflict',
                code: 'CATEGORY_STRUCTURE_CONFLICT',
              },
              { status: 409 },
            )

          return HttpResponse.json({ structureRevision: 12 })
        },
      ),
    )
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
    render(
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>,
    )

    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Move B up' }))
    await user.click(screen.getByRole('button', { name: 'Confirm order' }))
    await screen.findByText(/The hierarchy changed after this proposal/)
    await waitFor(() => expect(reads).toBe(2))
    expect(payloads[0]).toMatchObject({
      orderedIds: [ids[1], ids[0], ids[2]],
      expectedStructureRevision: 10,
    })
    expect(screen.getByRole('button', { name: 'Confirm order' })).toBeDisabled()

    await user.click(
      screen.getByRole('button', {
        name: 'Rebuild proposal from current order',
      }),
    )
    await user.click(screen.getByRole('button', { name: 'Confirm order' }))
    await waitFor(() => expect(payloads).toHaveLength(2))
    expect(payloads[1]).toMatchObject({
      orderedIds: [ids[2], ids[1], ids[0]],
      expectedStructureRevision: 11,
    })
  })

  it('keeps a move bound to its original versions until the admin reviews the refreshed structure', async () => {
    const user = userEvent.setup()
    const payloads: Record<string, unknown>[] = []
    let reads = 0
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () => {
        reads++

        return HttpResponse.json({
          structureRevision: reads === 1 ? 20 : 21,
          maxDepth: 8,
          categories: [node(ids[0]!, 'A', 0), node(ids[1]!, 'B', 1)],
        })
      }),
      http.post(
        `*/api/ecommerce/admin/categories/${ids[0]}/move`,
        async ({ request }) => {
          payloads.push((await request.json()) as Record<string, unknown>)
          if (payloads.length === 1)
            return HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Conflict',
                code: 'CATEGORY_STRUCTURE_CONFLICT',
              },
              { status: 409 },
            )

          return HttpResponse.json({ structureRevision: 22 })
        },
      ),
    )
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
    render(
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>,
    )

    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Move A' }))
    await user.selectOptions(screen.getByLabelText('New parent'), ids[1]!)
    await user.click(screen.getByRole('button', { name: 'Move' }))
    await screen.findByText(/The hierarchy or category changed after this move/)
    await waitFor(() => expect(reads).toBe(2))
    expect(payloads).toHaveLength(1)
    expect(payloads[0]).toMatchObject({ expectedStructureRevision: 20 })
    expect(screen.getByRole('button', { name: /^Move$/ })).toBeDisabled()

    await user.click(
      screen.getByRole('button', {
        name: 'Review move against latest structure',
      }),
    )
    await user.click(screen.getByRole('button', { name: /^Move$/ }))
    await waitFor(() => expect(payloads).toHaveLength(2))
    expect(payloads[1]).toMatchObject({
      parentId: ids[1],
      expectedVersion: 1,
      expectedStructureRevision: 21,
    })
  })
})

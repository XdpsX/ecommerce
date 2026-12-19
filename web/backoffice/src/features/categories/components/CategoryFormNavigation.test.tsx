import { CategoryFormDialog } from './CategoryFormDialog'
import i18n from '@/app/i18n'
import { SessionContext } from '@/features/auth/session'
import { testSession } from '@/test/renderWithRouter'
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
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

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
      HttpResponse.json({ slug: 'unsaved-name' }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

describe('unsaved Category navigation', () => {
  it('blocks route navigation until confirmed and warns before unload', async () => {
    const user = userEvent.setup()
    const rootRoute = createRootRoute({ component: Outlet })
    const formRoute = createRoute({
      getParentRoute: () => rootRoute,
      path: '/categories',
      component: () => (
        <CategoryFormDialog nodes={[]} onClose={vi.fn()} onSaved={vi.fn()} />
      ),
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
    await user.type(
      await screen.findByRole('textbox', { name: 'Name' }),
      'Unsaved name',
    )

    const unload = new Event('beforeunload', { cancelable: true })
    fireEvent(window, unload)
    expect(unload.defaultPrevented).toBe(true)

    act(() => {
      void router.navigate({ to: '/other' } as never)
    })
    const prompt = await screen.findByRole('alertdialog')
    expect(prompt).toHaveTextContent('Discard unsaved changes?')
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue(
      'Unsaved name',
    )

    act(() => {
      void router.navigate({ to: '/other' } as never)
    })
    await screen.findByRole('alertdialog')
    await user.click(screen.getByRole('button', { name: 'Discard changes' }))
    expect(await screen.findByText('Other route')).toBeInTheDocument()
  })

  it('warns on route leave and unload while a dirty category save is pending', async () => {
    const user = userEvent.setup()
    let finishSave!: (response: Response) => void
    server.use(
      http.put(
        '*/api/ecommerce/admin/categories/category-1',
        async () =>
          await new Promise<Response>((resolve) => {
            finishSave = resolve
          }),
      ),
    )
    const rootRoute = createRootRoute({ component: Outlet })
    const formRoute = createRoute({
      getParentRoute: () => rootRoute,
      path: '/categories',
      component: () => (
        <CategoryFormDialog
          category={{
            id: 'category-1',
            parentId: null,
            name: 'Audio',
            slug: 'audio',
            description: null,
            imageAssetId: null,
            image: null,
            status: 'INACTIVE',
            visibility: 'PRIVATE',
            displayOrder: 0,
            version: 1,
            structureRevision: 1,
            createdAt: '2026-01-01T00:00:00Z',
            createdBy: 'admin',
            updatedAt: '2026-01-01T00:00:00Z',
            updatedBy: 'admin',
            effectivelyVisible: false,
            breadcrumb: ['Audio'],
          }}
          nodes={[]}
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      ),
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
    await user.type(
      await screen.findByRole('textbox', { name: 'Description' }),
      'Unsaved draft',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))
    await waitFor(() => expect(finishSave).toBeDefined())

    act(() => {
      void router.navigate({ to: '/other' } as never)
    })
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'A category save is still in progress. Leaving now may hide its result.',
    )
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))

    const unload = new Event('beforeunload', { cancelable: true })
    fireEvent(window, unload)
    expect(unload.defaultPrevented).toBe(true)

    finishSave(
      HttpResponse.json(
        {
          type: 'about:blank',
          title: 'Unavailable',
          status: 503,
          detail: 'Try again later',
        },
        { status: 503 },
      ),
    )
    expect(
      await screen.findByText(/request could not be completed/i),
    ).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Description' })).toHaveValue(
      'Unsaved draft',
    )
  })
})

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
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const ids = ['a', 'b', 'x'].map(
  (id) =>
    `${id.repeat(8)}-${id.repeat(4)}-4${id.repeat(3)}-8${id.repeat(3)}-${id.repeat(12)}`,
)

function categoryId(index: number) {
  return `00000000-0000-4000-8000-${index.toString().padStart(12, '0')}`
}

function node(
  id: string,
  name: string,
  displayOrder: number,
  visible = true,
  parentId: string | null = null,
  depth = 1,
) {
  return {
    category: {
      id,
      parentId,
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
      breadcrumb: [name],
    },
    depth,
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
  const categoriesRoute = createRoute({
    getParentRoute: () => rootRoute,
    path: '/categories',
    component: () => <h1>Categories list</h1>,
  })
  const router = createRouter({
    routeTree: rootRoute.addChildren([structureRoute, categoriesRoute]),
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

function dropCategory(
  name: string,
  draggedId: string,
  position: 'before' | 'inside' | 'after',
  clientX = 0,
  indicatorName = name,
) {
  const row = screen
    .getByText(name, { exact: true })
    .closest('[draggable="true"]')!
  vi.spyOn(row, 'getBoundingClientRect').mockReturnValue(
    new DOMRect(0, 100, 1000, 60),
  )
  const eventOptions = {
    bubbles: true,
    cancelable: true,
    clientY: position === 'before' ? 105 : position === 'after' ? 155 : 130,
    clientX,
  }
  const transfer = { getData: () => draggedId, types: ['text/category-id'] }
  const overEvent = new MouseEvent('dragover', eventOptions)
  Object.defineProperty(overEvent, 'dataTransfer', { value: transfer })
  fireEvent(row, overEvent)
  const indicatorRow = screen
    .getByText(indicatorName, { exact: true })
    .closest('[draggable="true"]')!
  expect(indicatorRow).toHaveAttribute(
    'data-drop-position',
    indicatorName === name ? position : 'after',
  )
  expect(screen.getByRole('status')).toHaveTextContent(
    position === 'inside'
      ? `Make a child of ${indicatorName}`
      : `Move ${indicatorName === name ? position : 'after'} ${indicatorName}`,
  )
  const event = new MouseEvent('drop', eventOptions)
  Object.defineProperty(event, 'dataTransfer', {
    value: transfer,
  })
  fireEvent(row, event)
  expect(indicatorRow).not.toHaveAttribute('data-drop-position')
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
  it('previews outdenting the last child below the remaining sibling at root indentation', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 3,
          categories: [
            node(ids[0]!, 'Category 3', 0),
            node(ids[1]!, 'Child 1', 0, true, ids[0], 2),
            node(ids[2]!, 'Child 2', 1, true, ids[0], 2),
          ],
        }),
      ),
    )
    renderPage()
    await screen.findByText('Child 2', { exact: true })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    expect(screen.queryByText(/Drop between rows/)).not.toBeInTheDocument()
    expect(
      screen.getByText('The complete hierarchy. Maximum depth: 3 levels.'),
    ).toBeVisible()
    const row = screen
      .getByText('Child 2', { exact: true })
      .closest('[draggable="true"]')!
    vi.spyOn(row, 'getBoundingClientRect').mockReturnValue(
      new DOMRect(0, 100, 1000, 60),
    )
    vi.spyOn(
      screen.getByText('Child 2', { exact: true }),
      'getBoundingClientRect',
    ).mockReturnValue(new DOMRect(124, 100, 100, 20))
    const transfer = {
      setData: vi.fn(),
      setDragImage: vi.fn(),
      types: ['text/category-id'],
      getData: () => ids[2]!,
    }
    const start = new MouseEvent('dragstart', { bubbles: true, clientX: 124 })
    Object.defineProperty(start, 'dataTransfer', { value: transfer })
    fireEvent(screen.getByRole('button', { name: 'Drag Child 2' }), start)
    const over = new MouseEvent('dragover', {
      bubbles: true,
      cancelable: true,
      clientX: 100,
      clientY: 155,
    })
    Object.defineProperty(over, 'dataTransfer', { value: transfer })
    fireEvent(row, over)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Move after Category 3',
    )
    const previousRow = screen
      .getByText('Child 1', { exact: true })
      .closest('[draggable="true"]')!
    expect(
      previousRow.querySelector('[data-category-drop-indicator="after"]'),
    ).toHaveStyle({ left: '100px' })
    expect(row.querySelector('[data-category-drop-indicator]')).toBeNull()
    const drop = new MouseEvent('drop', {
      bubbles: true,
      cancelable: true,
      clientX: 100,
      clientY: 155,
    })
    Object.defineProperty(drop, 'dataTransfer', { value: transfer })
    fireEvent(row, drop)
    const parent = screen
      .getByText('Category 3', { exact: true })
      .closest('li')!
    expect(
      within(parent).queryByText('Child 2', { exact: true }),
    ).not.toBeInTheDocument()
    expect(screen.getByText('Child 2', { exact: true })).toBeVisible()
  })

  it.each([0, 1])(
    'uses horizontal alignment to drop at depth %s after a child row',
    async (depth) => {
      const user = userEvent.setup()
      let payload: Record<string, unknown> | undefined
      const categories = [
        node(ids[2]!, 'Category 4', 0),
        node(ids[0]!, 'Category 3', 1),
        node(ids[1]!, 'Category 3.1', 0, true, ids[0], 2),
      ]
      server.use(
        http.get('*/api/ecommerce/admin/categories/structure', () =>
          HttpResponse.json({ structureRevision: 12, maxDepth: 8, categories }),
        ),
        http.put(
          '*/api/ecommerce/admin/categories/structure',
          async ({ request }) => {
            payload = (await request.json()) as Record<string, unknown>

            return HttpResponse.json({
              structureRevision: 13,
              maxDepth: 8,
              categories: [],
            })
          },
        ),
      )
      renderPage()
      await screen.findByText('Category 3.1', { exact: true })
      await user.click(screen.getByRole('button', { name: 'Edit structure' }))
      vi.spyOn(
        screen.getByRole('button', { name: 'Drag Category 3.1' }),
        'getBoundingClientRect',
      ).mockReturnValue(new DOMRect(108, 100, 32, 32))
      // Start off-centre on the source handle: horizontal intent must follow
      // the grab point, rather than the target name or handle centre.
      const start = new MouseEvent('dragstart', { bubbles: true, clientX: 80 })
      Object.defineProperty(start, 'dataTransfer', {
        value: { setData: vi.fn(), setDragImage: vi.fn() },
      })
      fireEvent(screen.getByRole('button', { name: 'Drag Category 4' }), start)
      dropCategory(
        'Category 3.1',
        ids[2]!,
        'after',
        80 + depth * 24,
        depth === 0 ? 'Category 3' : 'Category 3.1',
      )
      const parent = screen
        .getByText('Category 3', { exact: true })
        .closest('li')!
      expect(
        Boolean(within(parent).queryByText('Category 4', { exact: true })),
      ).toBe(depth === 1)
      await user.click(screen.getByRole('button', { name: 'Save changes' }))
      await waitFor(() => expect(payload).toBeDefined())
      expect(payload).toMatchObject(
        depth === 0
          ? {
              moves: [],
              orders: [{ parentId: null, orderedIds: [ids[0], ids[2]] }],
            }
          : {
              moves: [
                { categoryId: ids[2], parentId: ids[0], afterId: ids[1] },
              ],
              orders: [{ parentId: ids[0], orderedIds: [ids[1], ids[2]] }],
            },
      )
    },
  )

  it('moves across parents and saves the edge position in the same batch', async () => {
    const user = userEvent.setup()
    let payload: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 8,
          categories: [
            node(ids[0]!, 'Parent', 0),
            node(ids[1]!, 'Child', 0, true, ids[0], 2),
            node(ids[2]!, 'Moving', 1),
          ],
        }),
      ),
      http.put(
        '*/api/ecommerce/admin/categories/structure',
        async ({ request }) => {
          payload = (await request.json()) as Record<string, unknown>

          return HttpResponse.json({
            structureRevision: 13,
            maxDepth: 8,
            categories: [],
          })
        },
      ),
    )
    renderPage()
    await screen.findByText('Child', { exact: true })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    dropCategory('Child', ids[2]!, 'before')
    const parent = screen.getByText('Parent', { exact: true }).closest('li')!
    expect(within(parent).getByText('Moving', { exact: true })).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(payload).toBeDefined())
    expect(payload).toMatchObject({
      moves: [{ categoryId: ids[2], parentId: ids[0], beforeId: ids[1] }],
      orders: [{ parentId: ids[0], orderedIds: [ids[2], ids[1]] }],
    })
  })

  it('uses the complete row as the drag image when starting from its handle', async () => {
    const user = userEvent.setup()
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    const handle = screen.getByRole('button', { name: 'Drag A' })
    const row = screen
      .getByText('A', { exact: true })
      .closest('[draggable="true"]')!
    const setDragImage = vi.fn()
    fireEvent.dragStart(handle, {
      dataTransfer: { setData: vi.fn(), setDragImage },
    })
    expect(setDragImage).toHaveBeenCalledWith(
      row,
      expect.any(Number),
      expect.any(Number),
    )
  })

  it('drops a sibling into the middle of a collapsed category and reveals its new child', async () => {
    const user = userEvent.setup()
    let payload: Record<string, unknown> | undefined
    const categories = [
      node(ids[0]!, 'A', 0),
      node(ids[1]!, 'B', 1),
      node(ids[2]!, 'Child', 0, true, ids[1], 2),
    ]
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({ structureRevision: 12, maxDepth: 8, categories }),
      ),
      http.put(
        '*/api/ecommerce/admin/categories/structure',
        async ({ request }) => {
          payload = (await request.json()) as Record<string, unknown>

          return HttpResponse.json({
            structureRevision: 13,
            maxDepth: 8,
            categories,
          })
        },
      ),
    )
    renderPage()
    await screen.findByText('Child', { exact: true })
    await user.click(screen.getByRole('button', { name: 'Collapse category' }))
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    dropCategory('B', ids[0]!, 'inside')
    const parent = screen.getByText('B', { exact: true }).closest('li')!
    expect(within(parent).getByText('A', { exact: true })).toBeVisible()
    expect(within(parent).getByText('Child', { exact: true })).toBeVisible()
    expect(payload).toBeUndefined()
    await user.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(payload).toBeDefined())
    expect(payload).toMatchObject({
      moves: [{ categoryId: ids[0], parentId: ids[1], afterId: ids[2] }],
      orders: [],
    })
  })

  it.each(['before', 'after'] as const)(
    'drops at the %s edge as a sibling reorder',
    async (position) => {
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
              categories: [],
            })
          },
        ),
      )
      renderPage()
      await screen.findByRole('heading', { name: 'Category structure' })
      await user.click(screen.getByRole('button', { name: 'Edit structure' }))
      dropCategory('A', ids[1]!, position)
      const orderedIds =
        position === 'before'
          ? [ids[1], ids[0], ids[2]]
          : [ids[0], ids[1], ids[2]]
      expect(
        screen
          .getAllByRole('button', { name: /Drag / })
          .map((handle) => handle.getAttribute('aria-label')),
      ).toEqual(
        position === 'before'
          ? ['Drag B', 'Drag A', 'Drag Hidden X']
          : ['Drag A', 'Drag B', 'Drag Hidden X'],
      )
      await user.click(screen.getByRole('button', { name: 'Save changes' }))
      await waitFor(() => expect(payload).toBeDefined())
      expect(payload).toMatchObject({
        moves: [],
        orders: [{ parentId: null, orderedIds }],
      })
    },
  )

  it('rejects dropping a parent at the edge of its own child', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 8,
          categories: [
            node(ids[0]!, 'A', 0),
            node(ids[1]!, 'B', 0, true, ids[0], 2),
          ],
        }),
      ),
    )
    renderPage()
    await screen.findByText('B', { exact: true })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    dropCategory('B', ids[0]!, 'before')
    expect(screen.getByRole('alert')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled()
  })

  it('keeps child disclosure separate from edit-only drag handles', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 8,
          categories: [
            node(categoryId(1), 'Parent', 0),
            node(categoryId(2), 'Child', 0, true, categoryId(1), 2),
            node(categoryId(3), 'Grandchild', 0, true, categoryId(2), 3),
          ],
        }),
      ),
    )
    renderPage()
    await screen.findByText('Grandchild', { exact: true })
    expect(
      screen.getAllByRole('button', { name: 'Collapse category' }),
    ).toHaveLength(2)
    expect(
      screen.queryByRole('button', { name: /Drag / }),
    ).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    expect(screen.getAllByRole('button', { name: /Drag / })).toHaveLength(3)
    await user.click(
      screen.getAllByRole('button', { name: 'Collapse category' })[0]!,
    )
    expect(screen.queryByText('Child', { exact: true })).not.toBeInTheDocument()
    expect(
      screen.queryByText('Grandchild', { exact: true }),
    ).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Expand category' }))
    expect(screen.getByText('Grandchild', { exact: true })).toBeInTheDocument()
  })

  it('reorders siblings with the keyboard from a drag handle', async () => {
    const user = userEvent.setup()
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    screen.getByRole('button', { name: 'Drag B' }).focus()
    await user.keyboard('{ArrowUp}')
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeEnabled()
    const handles = screen.getAllByRole('button', { name: /Drag / })
    expect(handles.map((handle) => handle.getAttribute('aria-label'))).toEqual([
      'Drag A',
      'Drag B',
      'Drag Hidden X',
    ])
  })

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
    await selectFieldOption(
      user,
      screen.getByLabelText('Show'),
      'Effectively visible',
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

  it('lets a leaf move under a deep category after that category moves to root', async () => {
    const user = userEvent.setup()
    const chain = Array.from({ length: 8 }, (_, index) =>
      node(
        categoryId(index + 10),
        `D${index + 1}`,
        0,
        true,
        index === 0 ? null : categoryId(index + 9),
        index + 1,
      ),
    )
    const leafId = categoryId(18)
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 8,
          categories: [...chain, node(leafId, 'M', 1)],
        }),
      ),
    )
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))

    await user.click(screen.getByRole('button', { name: 'Move D8' }))
    const deepNodeDialog = screen.getByRole('dialog', { name: 'Move D8' })
    await selectFieldOption(user, screen.getByLabelText('New parent'), 'Root')
    await user.click(
      within(deepNodeDialog).getByRole('button', { name: 'Move' }),
    )

    await user.click(screen.getByRole('button', { name: 'Move M' }))
    const leafDialog = screen.getByRole('dialog', { name: 'Move M' })
    await selectFieldOption(user, screen.getByLabelText('New parent'), 'D8')
    await user.click(within(leafDialog).getByRole('button', { name: 'Move' }))

    expect(
      screen.queryByText(
        'That destination would exceed the maximum category depth.',
      ),
    ).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeEnabled()
  })

  it('rejects a drag beneath a destination moved deeper in the current draft', async () => {
    const user = userEvent.setup()
    const chain = Array.from({ length: 6 }, (_, index) =>
      node(
        categoryId(index + 20),
        `D${index + 1}`,
        0,
        true,
        index === 0 ? null : categoryId(index + 19),
        index + 1,
      ),
    )
    const destinationId = categoryId(26)
    const destinationChildId = categoryId(27)
    const sourceId = categoryId(28)
    const sourceChildId = categoryId(29)
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 12,
          maxDepth: 8,
          categories: [
            ...chain,
            node(destinationId, 'Destination M', 1),
            node(
              destinationChildId,
              'Destination child',
              0,
              true,
              destinationId,
              2,
            ),
            node(sourceId, 'Source S', 2),
            node(sourceChildId, 'Source child', 0, true, sourceId, 2),
          ],
        }),
      ),
    )
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    await user.click(screen.getByRole('button', { name: 'Move Destination M' }))
    const dialog = screen.getByRole('dialog', { name: 'Move Destination M' })
    await selectFieldOption(
      user,
      screen.getByLabelText('New parent'),
      'D1 / D2 / D3 / D4 / D5 / D6',
    )
    await user.click(within(dialog).getByRole('button', { name: 'Move' }))

    const targetRow = screen
      .getByText('Destination M')
      .closest('[draggable="true"]')
    expect(targetRow).not.toBeNull()
    const dropEvent = new Event('drop', { bubbles: true, cancelable: true })
    Object.defineProperty(dropEvent, 'dataTransfer', {
      value: { getData: () => sourceId },
    })
    fireEvent(targetRow!, dropEvent)

    expect(screen.getByRole('alert')).toHaveTextContent(
      'That destination would exceed the maximum category depth.',
    )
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

  it('closes the discard dialog when keeping edits or pressing Escape', async () => {
    const user = userEvent.setup()
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    await user.click(screen.getByRole('button', { name: 'Move B up' }))
    await user.click(screen.getByRole('link', { name: 'View list' }))

    const dialog = screen.getByRole('dialog', {
      name: 'Discard structure changes?',
    })
    await waitFor(() => expect(dialog).toHaveAttribute('open'))
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    await waitFor(() => expect(dialog).not.toHaveAttribute('open'))
    expect(
      screen.getByRole('heading', { name: 'Category structure' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'View list' }))
    await waitFor(() => expect(dialog).toHaveAttribute('open'))
    fireEvent(dialog, new Event('cancel', { cancelable: true }))
    await waitFor(() => expect(dialog).not.toHaveAttribute('open'))
    expect(
      screen.getByRole('heading', { name: 'Category structure' }),
    ).toBeInTheDocument()
  })

  it('completes navigation after confirming discard', async () => {
    const user = userEvent.setup()
    renderPage()
    await screen.findByRole('heading', { name: 'Category structure' })
    await user.click(screen.getByRole('button', { name: 'Edit structure' }))
    await user.click(screen.getByRole('button', { name: 'Move B up' }))
    await user.click(screen.getByRole('link', { name: 'View list' }))
    await user.click(screen.getByRole('button', { name: 'Discard changes' }))

    expect(
      await screen.findByRole('heading', { name: 'Categories list' }),
    ).toBeInTheDocument()
  })
})
import { selectFieldOption } from '@/test/selectFieldOption'

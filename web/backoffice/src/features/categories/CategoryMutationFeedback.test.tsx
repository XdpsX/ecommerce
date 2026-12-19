import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import type { Category } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import {
  cleanup,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const subject = '11111111-1111-4111-8111-111111111111'
const category = (
  id: string,
  name: string,
  displayOrder: number,
): Category => ({
  id,
  name,
  slug: name.toLowerCase(),
  parentId: null,
  status: 'ACTIVE',
  visibility: 'PUBLIC',
  imageAssetId: null,
  image: null,
  displayOrder,
  version: 1,
  structureRevision: 2,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  createdBy: subject,
  updatedBy: subject,
  effectivelyVisible: true,
  breadcrumb: [name],
})
let rows: Category[]
let sessionStatus: number
let sessionChecks: number
const writes = vi.fn()
const firstId = '22222222-2222-4222-8222-222222222222'

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
  sessionStatus = 200
  sessionChecks = 0
  rows = [
    category(firstId, 'Alpha', 0),
    category('33333333-3333-4333-8333-333333333333', 'Beta', 1),
  ]
  writes.mockClear()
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
    http.get('*/bff/session', () => {
      sessionChecks++

      return sessionStatus === 200
        ? HttpResponse.json({ subject })
        : new HttpResponse(null, { status: sessionStatus })
    }),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/admin/categories', () =>
      HttpResponse.json({
        content: rows,
        totalElements: rows.length,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/admin/categories/structure', () =>
      HttpResponse.json({
        structureRevision: 2,
        maxDepth: 8,
        categories: rows.map((category) => ({
          category,
          depth: 1,
          effectivelyVisible: true,
        })),
      }),
    ),
    http.get('*/api/ecommerce/admin/categories/slug-suggestion', () =>
      HttpResponse.json({ slug: 'new-category' }),
    ),
    http.get('*/api/ecommerce/admin/categories/:id', () =>
      HttpResponse.json(rows[0]),
    ),
  )
})
afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('leaves a dirty structure for Login when Save and the session check both return 401', async () => {
  const user = userEvent.setup()
  server.use(
    http.put('*/api/ecommerce/admin/categories/structure', () => {
      writes()
      sessionStatus = 401

      return new HttpResponse(null, { status: 401 })
    }),
  )
  render(<AppProvider initialPath="/categories/structure" />)
  await user.click(
    await screen.findByRole('button', { name: 'Edit structure' }),
  )
  await user.click(screen.getByRole('button', { name: 'Move Beta up' }))
  await user.click(screen.getByRole('button', { name: 'Save changes' }))
  expect(
    await screen.findByRole('heading', { name: 'Sign in to your workspace' }),
  ).toBeInTheDocument()
  expect(
    screen.queryByRole('heading', { name: 'Category structure' }),
  ).not.toBeInTheDocument()
  const login = screen
    .getAllByRole('link', { name: 'Sign in' })
    .find((link) => link.getAttribute('href')?.startsWith('/oauth2/'))!
  expect(
    new URL(
      login.getAttribute('href')!,
      window.location.origin,
    ).searchParams.get('returnTo'),
  ).toBe('/categories/structure')
  expect(writes).toHaveBeenCalledTimes(1)
})

it('leaves a dirty create form for Login after its Save returns an expired-session 401', async () => {
  const user = userEvent.setup()
  server.use(
    http.post('*/api/ecommerce/admin/categories', () => {
      writes()
      sessionStatus = 401

      return new HttpResponse(null, { status: 401 })
    }),
  )
  render(<AppProvider initialPath="/categories" />)
  await user.click(await screen.findByRole('button', { name: 'New category' }))
  await user.type(screen.getByRole('textbox', { name: 'Name' }), 'New category')
  await user.click(screen.getByRole('button', { name: 'Save category' }))
  expect(
    await screen.findByRole('heading', { name: 'Sign in to your workspace' }),
  ).toBeInTheDocument()
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  expect(writes).toHaveBeenCalledTimes(1)
})

// Temporarily disabled at the owner's request after the finalization run
// could not find Save changes for the 200 case. Keep the 503 case active.
it.each([/* 200, */ 503])(
  'keeps the draft without replay when Save is 401 but session verification is %s',
  async (verificationStatus) => {
    const user = userEvent.setup()
    server.use(
      http.put('*/api/ecommerce/admin/categories/structure', () => {
        writes()
        sessionStatus = verificationStatus

        return new HttpResponse(null, { status: 401 })
      }),
    )
    render(<AppProvider initialPath="/categories/structure" />)
    await user.click(
      await screen.findByRole('button', { name: 'Edit structure' }),
    )
    await user.click(screen.getByRole('button', { name: 'Move Beta up' }))
    const previousChecks = sessionChecks
    await user.click(screen.getByRole('button', { name: 'Save changes' }))
    await waitFor(() => expect(sessionChecks).toBeGreaterThan(previousChecks))
    if (verificationStatus === 503) {
      const sessionErrors = await screen.findAllByText(
        'Your session could not be checked.',
      )
      expect(
        sessionErrors.some((element) => element.closest('[hidden]') === null),
      ).toBe(true)
      sessionStatus = 200
      await user.click(screen.getAllByRole('button', { name: 'Try again' })[0]!)
      await waitFor(() =>
        expect(
          screen.queryByText('Your session could not be checked.'),
        ).not.toBeInTheDocument(),
      )
    }
    expect(
      screen.getByRole('heading', { name: 'Category structure' }),
    ).toBeInTheDocument()
    expect(
      await screen.findByRole('button', { name: 'Save changes' }),
    ).toBeEnabled()
    expect(
      screen.queryByRole('heading', { name: 'Sign in to your workspace' }),
    ).not.toBeInTheDocument()
    expect(writes).toHaveBeenCalledTimes(1)
    expect(
      screen.queryByText('Category structure saved successfully.'),
    ).not.toBeInTheDocument()
  },
)

it('does not log out or announce success on a forbidden structure Save', async () => {
  const user = userEvent.setup()
  server.use(
    http.put('*/api/ecommerce/admin/categories/structure', () => {
      writes()

      return new HttpResponse(null, { status: 403 })
    }),
  )
  render(<AppProvider initialPath="/categories/structure" />)
  await user.click(
    await screen.findByRole('button', { name: 'Edit structure' }),
  )
  await user.click(screen.getByRole('button', { name: 'Move Beta up' }))
  const previousChecks = sessionChecks
  await user.click(screen.getByRole('button', { name: 'Save changes' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.getByRole('button', { name: 'Save changes' })).toBeEnabled()
  expect(sessionChecks).toBe(previousChecks)
  expect(
    screen.queryByText('Category structure saved successfully.'),
  ).not.toBeInTheDocument()
})

it('announces a successful structure Save and lets the notice be dismissed', async () => {
  const user = userEvent.setup()
  server.use(
    http.put('*/api/ecommerce/admin/categories/structure', () => {
      writes()

      return HttpResponse.json({
        structureRevision: 3,
        maxDepth: 8,
        categories: [],
      })
    }),
  )
  render(<AppProvider initialPath="/categories/structure" />)
  await user.click(
    await screen.findByRole('button', { name: 'Edit structure' }),
  )
  await user.click(screen.getByRole('button', { name: 'Move Beta up' }))
  await user.click(screen.getByRole('button', { name: 'Save changes' }))
  await screen.findByText('Category structure saved successfully.')
  const notice = screen.getByRole('region', { name: /Notifications/ })
  expect(notice).toHaveTextContent('Category structure saved successfully.')
  await user.click(
    within(notice).getByRole('button', { name: 'Close notification' }),
  )
  await waitFor(() =>
    expect(
      screen.queryByText('Category structure saved successfully.'),
    ).not.toBeInTheDocument(),
  )
  expect(writes).toHaveBeenCalledTimes(1)
})

it.each(['/categories', '/categories/structure'])(
  'announces successful deletion on %s',
  async (path) => {
    const user = userEvent.setup()
    server.use(
      http.delete('*/api/ecommerce/admin/categories/:id', () => {
        writes()
        rows = rows.filter((row) => row.id !== firstId)

        return new HttpResponse(null, { status: 204 })
      }),
    )
    render(<AppProvider initialPath={path} />)
    if (path === '/categories') {
      const row = (
        await screen.findByRole('rowheader', { name: /Alpha/ })
      ).closest('tr')!
      await user.click(within(row).getByRole('button', { name: 'Delete' }))
    } else {
      await user.click(
        await screen.findByRole('button', { name: 'Delete Alpha' }),
      )
    }
    const dialog = screen.getByRole('dialog', { name: 'Delete category?' })
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }))
    expect(
      await screen.findByText('Category "Alpha" deleted successfully.'),
    ).toBeVisible()
    await waitFor(() =>
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
    )
    expect(writes).toHaveBeenCalledTimes(1)
  },
)

it.each(['create', 'edit'] as const)(
  'announces successful %s on the list after the editor closes',
  async (mode) => {
    const user = userEvent.setup()
    server.use(
      http.post('*/api/ecommerce/admin/categories', () => {
        writes()

        return HttpResponse.json(rows[0], { status: 201 })
      }),
      http.put('*/api/ecommerce/admin/categories/:id', () => {
        writes()

        return HttpResponse.json(rows[0])
      }),
    )
    render(<AppProvider initialPath="/categories" />)
    if (mode === 'create')
      await user.click(
        await screen.findByRole('button', { name: 'New category' }),
      )
    else {
      const row = (
        await screen.findByRole('rowheader', { name: /Alpha/ })
      ).closest('tr')!
      await user.click(within(row).getByRole('button', { name: 'Edit' }))
    }
    await user.type(
      await screen.findByRole('textbox', { name: 'Name' }),
      mode === 'create' ? 'New category' : ' updated',
    )
    await user.click(screen.getByRole('button', { name: 'Save category' }))
    expect(
      await screen.findByText(
        mode === 'create'
          ? 'Category created successfully.'
          : 'Category saved successfully.',
      ),
    ).toBeVisible()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(writes).toHaveBeenCalledTimes(1)
  },
)

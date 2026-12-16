import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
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
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const ownerId = '11111111-1111-4111-8111-111111111111'
const shopId = '22222222-2222-4222-8222-222222222222'

function shop(overrides: Record<string, unknown> = {}) {
  return {
    id: shopId,
    ownerId,
    name: 'Original name',
    slug: 'original-name',
    description: 'Original description',
    currency: 'VND',
    status: 'PENDING',
    visibility: 'PRIVATE',
    version: 3,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: ownerId,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: ownerId,
    ...overrides,
  }
}

function problem(status: number, code: string) {
  return {
    type: 'about:blank',
    title: 'Conflict',
    status,
    detail: 'The Shop changed.',
    code,
  }
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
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
    http.get('*/bff/session', () => HttpResponse.json({ subject: ownerId })),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/admin/shops', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/identity/admin/administrators', () =>
      HttpResponse.json({
        items: [
          {
            id: ownerId,
            username: 'shop-owner',
            displayName: 'Shop Owner',
            enabled: true,
            roleCodes: [],
          },
        ],
        page: 0,
        size: 20,
        total: 1,
      }),
    ),
    http.get('*/api/identity/admin/administrators/:id', ({ params }) =>
      HttpResponse.json({
        id: params.id,
        username: 'shop-owner',
        displayName: 'Shop Owner',
        enabled: true,
        roleCodes: ['SHOP_OWNER'],
      }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

async function beginCreate(user: ReturnType<typeof userEvent.setup>) {
  render(<AppProvider initialPath="/platform/shops" />)
  await user.click(await screen.findByRole('link', { name: 'Shops' }))
  await screen.findByRole(
    'heading',
    { name: 'Shops', level: 1 },
    { timeout: 5000 },
  )
  await user.click(await screen.findByRole('button', { name: 'Create shop' }))
  await user.click(screen.getByRole('combobox', { name: /Owner account/ }))
  await user.click(await screen.findByRole('option', { name: /Shop Owner/ }))
  await screen.findByText('Enabled account with SHOP_OWNER role.')
  await user.type(screen.getByLabelText(/Name/), 'Lost response shop')
}

it.each([0, 502, 504])(
  'keeps an ambiguous create fenced until a successful reconciliation (%s)',
  async (statusCode) => {
    const user = userEvent.setup()
    const postRequests: unknown[] = []
    const reconciliationQueries: string[] = []
    let failReconciliation = true
    server.use(
      http.post('*/api/ecommerce/admin/shops', async ({ request }) => {
        postRequests.push(await request.json())
        if (statusCode === 0) return HttpResponse.error()

        return HttpResponse.json(
          { status: statusCode, code: 'UPSTREAM_FAILURE' },
          { status: statusCode },
        )
      }),
      http.get('*/api/ecommerce/admin/shops', ({ request }) => {
        if (new URL(request.url).searchParams.has('q')) {
          reconciliationQueries.push(
            new URL(request.url).searchParams.get('q') ?? '',
          )
          if (failReconciliation) {
            failReconciliation = false

            return HttpResponse.json(
              { status: 502, code: 'UPSTREAM_FAILURE' },
              { status: 502 },
            )
          }

          return HttpResponse.json({
            content: [
              shop({ name: 'Possible result', slug: 'lost-response-shop' }),
            ],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 20,
          })
        }

        return HttpResponse.json({
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
          size: 20,
        })
      }),
    )
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    await beginCreate(user)
    await user.click(screen.getByRole('button', { name: 'Save shop' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The write result is uncertain.',
    )
    expect(
      screen.queryByRole('button', {
        name: 'Review and explicitly submit again',
      }),
    ).not.toBeInTheDocument()
    expect(postRequests).toHaveLength(1)

    await user.click(screen.getByRole('button', { name: 'Continue editing' }))
    expect(screen.getByLabelText(/Name/)).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Save shop' })).toBeDisabled()
    await user.clear(screen.getByLabelText(/Slug/))
    await user.type(screen.getByLabelText(/Slug/), 'replacement-slug')
    expect(postRequests).toHaveLength(1)

    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The request could not be completed.',
    )
    expect(
      screen.queryByRole('button', {
        name: 'Review and explicitly submit again',
      }),
    ).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Save shop' })).toBeDisabled()
    expect(postRequests).toHaveLength(1)
    expect(reconciliationQueries).toEqual(['lost-response-shop'])

    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )
    expect(await screen.findByText(/Possible result/)).toBeVisible()
    expect(
      screen.getByText(
        'Checking the original submitted slug: lost-response-shop',
      ),
    ).toBeVisible()
    expect(
      screen.getByText(
        'A Shop matching submitted slug lost-response-shop is only a candidate; it does not prove this request created it.',
      ),
    ).toBeVisible()
    expect(reconciliationQueries).toEqual([
      'lost-response-shop',
      'lost-response-shop',
    ])
    await user.clear(screen.getByLabelText(/Slug/))
    await user.type(screen.getByLabelText(/Slug/), 'final-slug')
    expect(screen.getByRole('button', { name: 'Save shop' })).toBeDisabled()
    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )
    await waitFor(() =>
      expect(reconciliationQueries).toEqual([
        'lost-response-shop',
        'lost-response-shop',
        'lost-response-shop',
      ]),
    )
    const retry = await screen.findByRole('button', {
      name: 'Review and explicitly submit again',
    })
    await user.click(retry)
    await user.click(screen.getByRole('button', { name: 'Save shop' }))
    await waitFor(() => expect(postRequests).toHaveLength(2))
    expect(postRequests[1]).toMatchObject({ slug: 'final-slug' })
  },
)

it('reviews description and visibility before explicitly resubmitting a conflicted edit', async () => {
  const user = userEvent.setup()
  let detailReads = 0
  const updates: Record<string, unknown>[] = []
  server.use(
    http.get('*/api/ecommerce/admin/shops', () => {
      return HttpResponse.json({
        content: [shop()],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      })
    }),
    http.get('*/api/ecommerce/admin/shops/:id', () => {
      detailReads++

      return HttpResponse.json(
        detailReads === 1
          ? shop()
          : shop({
              name: 'Concurrent name',
              description: 'Concurrent description',
              visibility: 'PUBLIC',
              version: 4,
            }),
      )
    }),
    http.put('*/api/ecommerce/admin/shops/:id', async ({ request }) => {
      updates.push((await request.json()) as Record<string, unknown>)
      if (updates.length === 1)
        return HttpResponse.json(problem(409, 'SHOP_VERSION_CONFLICT'), {
          status: 409,
        })

      return HttpResponse.json(shop({ name: 'Renamed', version: 5 }))
    }),
  )
  render(<AppProvider initialPath="/platform/shops" />)
  await user.click(await screen.findByRole('link', { name: 'Shops' }))
  await user.click(await screen.findByRole('button', { name: 'Edit' }))
  await user.clear(await screen.findByLabelText(/Name/))
  await user.type(screen.getByLabelText(/Name/), 'Renamed')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))

  expect(
    await screen.findByText('Current: Concurrent description'),
  ).toBeVisible()
  expect(await screen.findByText('Current: Public')).toBeVisible()
  expect(screen.getByText('Draft: Original description')).toBeVisible()
  expect(screen.getByText('Draft: Private')).toBeVisible()
  await user.click(
    screen.getByRole('button', {
      name: 'Accept draft values and save using version 4',
    }),
  )
  await user.click(screen.getByRole('button', { name: 'Save shop' }))

  await waitFor(() => expect(updates).toHaveLength(2))
  expect(updates[1]).toMatchObject({
    name: 'Renamed',
    description: 'Original description',
    visibility: 'PRIVATE',
    expectedVersion: 4,
  })
})

it('selects visibility from a popup contained by the native editor dialog', async () => {
  const user = userEvent.setup()
  server.use(
    http.get('*/api/ecommerce/admin/shops', () =>
      HttpResponse.json({
        content: [shop()],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/admin/shops/:id', () =>
      HttpResponse.json(shop()),
    ),
  )
  render(<AppProvider initialPath="/platform/shops" />)
  await user.click(await screen.findByRole('link', { name: 'Shops' }))
  await user.click(await screen.findByRole('button', { name: 'Edit' }))

  const dialog = screen.getByRole('dialog', { name: 'Edit shop details' })
  const visibility = within(dialog).getByRole('combobox', {
    name: 'Visibility',
  })
  await user.click(visibility)
  const options = await screen.findByRole('listbox')

  expect(dialog).toContainElement(options)
  await user.click(screen.getByRole('option', { name: 'Public' }))
  expect(visibility).toHaveTextContent('Public')
})

it('counts and caps descriptions by Unicode code point without optionality copy', async () => {
  const user = userEvent.setup()
  await beginCreate(user)
  const description = screen.getByRole('textbox', { name: 'Description' })

  fireEvent.change(description, { target: { value: '😀'.repeat(3000) } })
  expect(description).toHaveValue('😀'.repeat(3000))
  expect(screen.getByText('3000 / 4000 characters')).toBeVisible()
  expect(
    screen.queryByText('Optional, up to 4,000 Unicode characters.'),
  ).not.toBeInTheDocument()

  fireEvent.change(description, { target: { value: '😀'.repeat(4001) } })
  expect(description).toHaveValue('😀'.repeat(4000))
  expect(screen.getByText('4000 / 4000 characters')).toBeVisible()
})

import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
import { onlineManager } from '@tanstack/react-query'
import {
  act,
  cleanup,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const owner = '11111111-1111-4111-8111-111111111111'
const shopA = '22222222-2222-4222-8222-222222222222'
const shopB = '33333333-3333-4333-8333-333333333333'

function capabilities(overrides: Record<string, boolean> = {}) {
  return {
    platform: false,
    categoryRead: false,
    categoryWrite: false,
    brandRead: false,
    brandWrite: false,
    variantOptionRead: false,
    variantOptionWrite: false,
    shopRegistryRead: false,
    shopProvision: false,
    shopRead: true,
    shopWrite: true,
    ...overrides,
  }
}

function shop(id: string, name: string, version = 1) {
  return {
    id,
    ownerId: owner,
    name,
    slug: name.toLowerCase().replaceAll(' ', '-'),
    description: 'Profile description',
    currency: 'VND',
    status: 'PENDING',
    visibility: 'PRIVATE',
    version,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: owner,
  }
}

function page(
  content: ReturnType<typeof shop>[],
  totalElements = content.length,
  totalPages = 1,
) {
  return { content, totalElements, totalPages, number: 0, size: 20 }
}

function installOwner(capability = capabilities()) {
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: owner })),
    http.get('*/api/ecommerce/workspaces', () => HttpResponse.json(capability)),
    http.get('*/api/ecommerce/shops', ({ request }) => {
      const url = new URL(request.url)
      const selectedPage = Number(url.searchParams.get('page') ?? 0)
      if (selectedPage === 0)
        return HttpResponse.json(page([shop(shopA, 'Shop A')], 21, 2))

      return HttpResponse.json(page([shop(shopB, 'Shop B')], 21, 2))
    }),
    http.get('*/api/ecommerce/shops/:id', ({ params }) => {
      const id = String(params.id)

      return id === shopA
        ? HttpResponse.json(shop(shopA, 'Shop A'))
        : HttpResponse.json(shop(shopB, 'Shop B'))
    }),
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
  sessionStorage.clear()
  installOwner()
})

afterEach(() => {
  cleanup()
  onlineManager.setOnline(true)
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('routes an Owner-only session to discovery and shows the authoritative empty state', async () => {
  const user = userEvent.setup()
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json(capabilities({ shopRead: true, shopWrite: false })),
    ),
    http.get('*/api/ecommerce/shops', () => HttpResponse.json(page([], 0, 0))),
  )

  render(<AppProvider initialPath="/" />)

  expect(
    await screen.findByRole('heading', { name: 'Shop workspace' }),
  ).toBeVisible()
  expect(
    screen.getByText('No shops are assigned to this account.'),
  ).toBeVisible()
  expect(
    screen.queryByRole('link', { name: 'Categories' }),
  ).not.toBeInTheDocument()
  await user.selectOptions(
    screen.getByRole('combobox', { name: 'Workspace' }),
    'shops',
  )
})

it('keeps a dual-role session on the Platform landing with both workspaces available', async () => {
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json(
        capabilities({
          platform: true,
          categoryRead: true,
          shopRead: true,
          shopWrite: true,
        }),
      ),
    ),
  )
  render(<AppProvider initialPath="/" />)

  expect(
    await screen.findByRole('heading', { name: 'Dashboard' }),
  ).toBeVisible()
  const workspace = screen.getByRole('combobox', { name: 'Workspace' })
  expect(
    within(workspace).getByRole('option', { name: 'Platform workspace' }),
  ).toBeInTheDocument()
  expect(
    within(workspace).getByRole('option', { name: 'My shops' }),
  ).toBeInTheDocument()
})

it('keeps a foreign Shop deep link scoped and does not render Shop data', async () => {
  server.use(
    http.get('*/api/ecommerce/shops/:id', () =>
      HttpResponse.json(
        { status: 404, code: 'NOT_FOUND', detail: 'Not found' },
        { status: 404 },
      ),
    ),
  )
  render(<AppProvider initialPath={`/shops/${shopB}/profile`} />)

  const accessError = await screen.findByRole('alert')
  expect(accessError).toBeVisible()
  expect(accessError).not.toHaveTextContent(/Shop B|Profile description/)
  expect(
    screen.queryByRole('textbox', { name: 'Name' }),
  ).not.toBeInTheDocument()
})

it('shows a retry state when the only Shop detail cannot be verified', async () => {
  let attempts = 0
  server.use(
    http.get('*/api/ecommerce/shops', () =>
      HttpResponse.json(page([shop(shopA, 'Shop A')])),
    ),
    http.get('*/api/ecommerce/shops/:id', () => {
      attempts++

      return attempts === 1
        ? HttpResponse.json(
            { status: 503, code: 'UNAVAILABLE' },
            { status: 503 },
          )
        : HttpResponse.json(shop(shopA, 'Shop A'))
    }),
  )
  const user = userEvent.setup()
  render(<AppProvider initialPath="/shops" />)

  expect(
    await screen.findByText(
      'The shop could not be verified. Retry before opening it.',
    ),
  ).toBeVisible()
  await user.click(screen.getByRole('button', { name: 'Try again' }))
  expect(
    await screen.findByRole('heading', { name: 'Shop profile' }),
  ).toBeVisible()
  expect(attempts).toBeGreaterThanOrEqual(2)
})

it('paginates owned discovery and verifies a selected Shop before opening it', async () => {
  const user = userEvent.setup()
  const requestedPages: string[] = []
  server.use(
    http.get('*/api/ecommerce/shops', ({ request }) => {
      const url = new URL(request.url)
      const pageNumber = url.searchParams.get('page') ?? '0'
      requestedPages.push(pageNumber)

      return HttpResponse.json(
        pageNumber === '0'
          ? page([shop(shopA, 'Shop A')], 21, 2)
          : page([shop(shopB, 'Shop B')], 21, 2),
      )
    }),
  )
  render(<AppProvider initialPath="/shops" />)

  expect(await screen.findByRole('button', { name: /Shop A/ })).toBeVisible()
  await user.click(
    within(screen.getByRole('navigation', { name: 'Shop pages' })).getByRole(
      'button',
      { name: 'Next' },
    ),
  )
  expect(await screen.findByRole('button', { name: /Shop B/ })).toBeVisible()
  await user.click(screen.getByRole('button', { name: /Shop B/ }))
  expect(
    await screen.findByRole('heading', { name: 'Shop profile' }),
  ).toBeVisible()
  expect(requestedPages).toContain('1')
})

it('shows a retry action when a selected Shop cannot be verified', async () => {
  const user = userEvent.setup()
  let attempts = 0
  let failures = 0
  server.use(
    http.get('*/api/ecommerce/shops/:id', ({ params }) => {
      if (params.id !== shopB) return HttpResponse.json(shop(shopA, 'Shop A'))

      attempts++
      if (attempts === 1) {
        failures++

        return HttpResponse.json(
          { status: 503, code: 'UNAVAILABLE' },
          { status: 503 },
        )
      }

      return HttpResponse.json(shop(shopB, 'Shop B'))
    }),
  )
  render(<AppProvider initialPath="/shops" />)

  await user.click(
    within(
      await screen.findByRole('navigation', { name: 'Shop pages' }),
    ).getByRole('button', { name: 'Next' }),
  )
  await user.click(await screen.findByRole('button', { name: /Shop B/ }))
  expect(
    await screen.findByText(
      'The shop could not be verified. Retry before opening it.',
    ),
  ).toBeVisible()
  expect(
    screen.queryByRole('heading', { name: 'Shop profile' }),
  ).not.toBeInTheDocument()

  await user.click(screen.getByRole('button', { name: 'Try again' }))
  expect(
    await screen.findByRole('heading', { name: 'Shop profile' }),
  ).toBeVisible()
  expect(failures).toBe(1)
  expect(attempts).toBeGreaterThan(1)
})

it('does not let a late Shop A selection override a newer Shop B selection', async () => {
  const user = userEvent.setup()
  let releaseShopA: (() => void) | undefined
  let markShopAStarted: (() => void) | undefined
  let markShopAComplete: (() => void) | undefined
  const shopAStarted = new Promise<void>((resolve) => {
    markShopAStarted = resolve
  })
  const shopAComplete = new Promise<void>((resolve) => {
    markShopAComplete = resolve
  })
  server.use(
    http.get('*/api/ecommerce/shops/:id', async ({ params }) => {
      if (params.id !== shopA) return HttpResponse.json(shop(shopB, 'Shop B'))

      markShopAStarted?.()

      return await new Promise((resolve) => {
        releaseShopA = () => {
          resolve(HttpResponse.json(shop(shopA, 'Shop A')))
          markShopAComplete?.()
        }
      })
    }),
  )
  render(<AppProvider initialPath="/shops" />)

  await user.click(await screen.findByRole('button', { name: /Shop A/ }))
  await shopAStarted
  await user.click(
    within(screen.getByRole('navigation', { name: 'Shop pages' })).getByRole(
      'button',
      { name: 'Next' },
    ),
  )
  await user.click(await screen.findByRole('button', { name: /Shop B/ }))
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Shop B',
  )

  releaseShopA?.()
  await shopAComplete
  expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Shop B')
})

it('keeps read-only profile fields disabled when shopWrite is absent', async () => {
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json(capabilities({ shopWrite: false })),
    ),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

  expect(await screen.findByRole('textbox', { name: 'Name' })).toBeDisabled()
  expect(screen.getByRole('combobox', { name: 'Visibility' })).toBeDisabled()
  expect(
    screen.queryByRole('button', { name: 'Save shop' }),
  ).not.toBeInTheDocument()
  expect(
    screen.getByText('You have read-only access to this shop.'),
  ).toBeVisible()
})

it('requires explicit review before retrying a version conflict and submits the latest version', async () => {
  const user = userEvent.setup()
  const requestVersions: number[] = []
  let writes = 0
  let reads = 0
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.put('*/api/ecommerce/shops/:id', async ({ request }) => {
      const body = (await request.json()) as {
        expectedVersion: number
        name: string
      }
      requestVersions.push(body.expectedVersion)
      writes++
      if (writes === 1)
        return HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Conflict',
            status: 409,
            detail: 'The shop changed.',
            code: 'SHOP_VERSION_CONFLICT',
          },
          { status: 409 },
        )

      return HttpResponse.json(shop(shopA, body.name, body.expectedVersion + 1))
    }),
    http.get('*/api/ecommerce/shops/:id', () => {
      reads++

      return HttpResponse.json(
        reads <= 2 ? shop(shopA, 'Shop A', 1) : shop(shopA, 'Latest name', 4),
      )
    }),
  )
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Draft name')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))
  await waitFor(() => expect(writes).toBe(1))
  expect(
    await screen.findByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).toBeVisible()
  expect(screen.getByText('Original: Profile description')).toBeInTheDocument()
  await user.click(
    screen.getByRole('button', { name: 'Review and explicitly submit again' }),
  )
  await waitFor(() => expect(requestVersions).toEqual([1, 4]))
  expect(await screen.findByText('Shop details saved.')).toBeVisible()
})

it('submits the version captured with the draft after the query refetches', async () => {
  const user = userEvent.setup()
  let reads = 0
  let returnLatest = false
  let submittedVersion: number | undefined
  server.use(
    http.get('*/api/ecommerce/shops/:id', () => {
      reads++

      return HttpResponse.json(
        returnLatest
          ? shop(shopA, 'Changed elsewhere', 2)
          : shop(shopA, 'Shop A', 1),
      )
    }),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.put('*/api/ecommerce/shops/:id', async ({ request }) => {
      const body = (await request.json()) as { expectedVersion: number }
      submittedVersion = body.expectedVersion

      return HttpResponse.json(
        {
          type: 'about:blank',
          title: 'Conflict',
          status: 409,
          detail: 'The shop changed.',
          code: 'SHOP_VERSION_CONFLICT',
        },
        { status: 409 },
      )
    }),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)
  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Old draft')

  const readsBeforeReconnect = reads
  returnLatest = true
  act(() => {
    onlineManager.setOnline(false)
    onlineManager.setOnline(true)
  })
  await waitFor(() => expect(reads).toBeGreaterThan(readsBeforeReconnect))
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Old draft',
  )
  await user.click(screen.getByRole('button', { name: 'Save shop' }))

  await waitFor(() => expect(submittedVersion).toBe(1))
  expect(
    await screen.findByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).toBeVisible()
})

it('does not restore reconciliation recovery after the user discards it', async () => {
  const user = userEvent.setup()
  let deferNextRead = false
  let releaseRead: (() => void) | undefined
  let markReadStarted: (() => void) | undefined
  const deferredReadStarted = new Promise<void>((resolve) => {
    markReadStarted = resolve
  })
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.put('*/api/ecommerce/shops/:id', () =>
      HttpResponse.json(
        {
          type: 'about:blank',
          title: 'Conflict',
          status: 409,
          detail: 'The shop changed.',
          code: 'SHOP_VERSION_CONFLICT',
        },
        { status: 409 },
      ),
    ),
    http.get('*/api/ecommerce/shops/:id', () => {
      if (deferNextRead) {
        deferNextRead = false
        markReadStarted?.()

        return new Promise((resolve) => {
          releaseRead = () =>
            resolve(HttpResponse.json(shop(shopA, 'Stale read', 3)))
        })
      }

      return HttpResponse.json(shop(shopA, 'Latest name', 2))
    }),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)
  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Draft')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))
  expect(
    await screen.findByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).toBeVisible()
  deferNextRead = true
  await user.click(screen.getByRole('button', { name: 'Check current state' }))
  await deferredReadStarted
  await user.click(screen.getByRole('button', { name: 'Discard draft' }))
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Latest name',
  )

  await act(async () => {
    releaseRead?.()
    await new Promise((resolve) => setTimeout(resolve, 0))
  })
  expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue(
    'Latest name',
  )
  expect(
    screen.queryByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).not.toBeInTheDocument()
})

it('does not restore recovery after a retry succeeds while reconciliation is pending', async () => {
  const user = userEvent.setup()
  let deferNextRead = false
  let writes = 0
  let releaseRead: (() => void) | undefined
  let markReadStarted: (() => void) | undefined
  const deferredReadStarted = new Promise<void>((resolve) => {
    markReadStarted = resolve
  })
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.put('*/api/ecommerce/shops/:id', async ({ request }) => {
      writes++
      const body = (await request.json()) as {
        expectedVersion: number
        name: string
      }
      if (writes === 1)
        return HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Conflict',
            status: 409,
            detail: 'The shop changed.',
            code: 'SHOP_VERSION_CONFLICT',
          },
          { status: 409 },
        )

      return HttpResponse.json(
        shop(shopA, 'Canonical saved name', body.expectedVersion + 1),
      )
    }),
    http.get('*/api/ecommerce/shops/:id', () => {
      if (deferNextRead) {
        deferNextRead = false
        markReadStarted?.()

        return new Promise((resolve) => {
          releaseRead = () =>
            resolve(HttpResponse.json(shop(shopA, 'Stale read', 3)))
        })
      }

      return HttpResponse.json(shop(shopA, 'Latest name', 2))
    }),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)
  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Draft')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))
  expect(
    await screen.findByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).toBeVisible()
  deferNextRead = true
  await user.click(screen.getByRole('button', { name: 'Check current state' }))
  await deferredReadStarted
  await user.click(
    screen.getByRole('button', { name: 'Review and explicitly submit again' }),
  )
  expect(await screen.findByText('Shop details saved.')).toBeVisible()

  await act(async () => {
    releaseRead?.()
    await new Promise((resolve) => setTimeout(resolve, 0))
  })
  expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue(
    'Canonical saved name',
  )
  expect(
    screen.queryByRole('heading', {
      name: 'This shop changed on the server',
    }),
  ).not.toBeInTheDocument()
})

it.each([
  [403, 'Your account does not have permission for this action.'],
  [404, 'This shop could not be found in your workspace.'],
] as const)(
  'removes the profile and recovery actions when reconciliation returns %s',
  async (status, message) => {
    const user = userEvent.setup()
    let conflictSubmitted = false
    let hideShop = false
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    server.use(
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.put('*/api/ecommerce/shops/:id', () => {
        conflictSubmitted = true

        return HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Conflict',
            status: 409,
            detail: 'The shop changed.',
            code: 'SHOP_VERSION_CONFLICT',
          },
          { status: 409 },
        )
      }),
      http.get('*/api/ecommerce/shops/:id', () => {
        if (hideShop)
          return HttpResponse.json(
            { status, code: status === 403 ? 'FORBIDDEN' : 'NOT_FOUND' },
            { status },
          )

        return HttpResponse.json(
          conflictSubmitted
            ? shop(shopA, 'Latest name', 2)
            : shop(shopA, 'Shop A', 1),
        )
      }),
    )
    render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)
    const name = await screen.findByRole('textbox', { name: 'Name' })
    await user.clear(name)
    await user.type(name, 'Draft')
    await user.click(screen.getByRole('button', { name: 'Save shop' }))

    expect(
      await screen.findByRole('heading', {
        name: 'This shop changed on the server',
      }),
    ).toBeVisible()
    expect(
      screen.getByRole('button', {
        name: 'Review and explicitly submit again',
      }),
    ).toBeVisible()
    hideShop = true
    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )

    expect(await screen.findByRole('alert')).toHaveTextContent(message)
    expect(
      screen.queryByRole('textbox', { name: 'Name' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', {
        name: 'Review and explicitly submit again',
      }),
    ).not.toBeInTheDocument()
    expect(screen.queryByText('Profile description')).not.toBeInTheDocument()
  },
)

it('reconciles an uncertain write without replaying it until the user explicitly retries', async () => {
  const user = userEvent.setup()
  const versions: number[] = []
  let writes = 0
  let reads = 0
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.put('*/api/ecommerce/shops/:id', async ({ request }) => {
      const body = (await request.json()) as {
        expectedVersion: number
        name: string
      }
      writes++
      versions.push(body.expectedVersion)
      if (writes === 1) return HttpResponse.error()

      return HttpResponse.json(shop(shopA, body.name, body.expectedVersion + 1))
    }),
    http.get('*/api/ecommerce/shops/:id', () => {
      reads++

      return HttpResponse.json(shop(shopA, 'Shop A', 1))
    }),
  )
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Uncertain draft')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))
  expect(
    await screen.findByRole('heading', {
      name: 'The save result is uncertain',
    }),
  ).toBeVisible()
  expect(writes).toBe(1)
  await user.click(
    screen.getByRole('button', { name: 'Review and explicitly submit again' }),
  )
  await waitFor(() => expect(versions).toEqual([1, 1]))
  expect(await screen.findByText('Shop details saved.')).toBeVisible()
  expect(reads).toBeGreaterThanOrEqual(3)
})

it('creates a new editor lifetime on A to B to A and reloads each canonical Shop', async () => {
  const user = userEvent.setup()
  const reads = new Map<string, number>()
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  server.use(
    http.get('*/api/ecommerce/shops/:id', ({ params }) => {
      const id = String(params.id)
      reads.set(id, (reads.get(id) ?? 0) + 1)

      return HttpResponse.json(shop(id, id === shopA ? 'Shop A' : 'Shop B'))
    }),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Shop A',
  )

  await user.selectOptions(
    screen.getByRole('combobox', { name: 'Workspace' }),
    'shops',
  )
  await screen.findByRole('heading', { name: 'Choose a shop' })
  await user.click(
    within(screen.getByRole('navigation', { name: 'Shop pages' })).getByRole(
      'button',
      { name: 'Next' },
    ),
  )
  await user.click(await screen.findByRole('button', { name: /Shop B/ }))
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Shop B',
  )

  await user.selectOptions(
    screen.getByRole('combobox', { name: 'Workspace' }),
    'shops',
  )
  await screen.findByRole('heading', { name: 'Choose a shop' })
  await user.click(await screen.findByRole('button', { name: /Shop A/ }))
  expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
    'Shop A',
  )
  expect(reads.get(shopA)).toBeGreaterThanOrEqual(2)
})

it('shows a retryable capability error and does not infer permissions from a failed request', async () => {
  let attempts = 0
  server.use(
    http.get('*/api/ecommerce/workspaces', () => {
      attempts++

      return HttpResponse.json({ status: 503 }, { status: 503 })
    }),
  )
  render(<AppProvider initialPath="/" />)

  await waitFor(() => expect(attempts).toBeGreaterThan(0))
  expect(
    await screen.findByRole('button', { name: 'Try again' }, { timeout: 3000 }),
  ).toBeVisible()
  expect(attempts).toBeGreaterThan(0)
  expect(
    screen.queryByRole('heading', { name: 'Dashboard' }),
  ).not.toBeInTheDocument()
  expect(
    screen.queryByRole('link', { name: 'Categories' }),
  ).not.toBeInTheDocument()
})

it('does not silently discard a dirty profile when workspace navigation is cancelled', async () => {
  const user = userEvent.setup()
  const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false)
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Unsaved draft')
  await user.click(screen.getByRole('button', { name: 'Switch workspace' }))
  expect(confirm).toHaveBeenCalled()
  expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue(
    'Unsaved draft',
  )
  expect(screen.getByRole('heading', { name: 'Shop profile' })).toBeVisible()
})

it.each(['success', 'error'] as const)(
  'fences a delayed Shop A mutation %s after a confirmed switch to Shop B',
  async (result) => {
    const user = userEvent.setup()
    let releaseWrite: (() => void) | undefined
    let markStarted: (() => void) | undefined
    let markComplete: (() => void) | undefined
    const writeStarted = new Promise<void>((resolve) => {
      markStarted = resolve
    })
    const writeComplete = new Promise<void>((resolve) => {
      markComplete = resolve
    })
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    server.use(
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.put('*/api/ecommerce/shops/:id', async () => {
        markStarted?.()

        return await new Promise((resolve) => {
          releaseWrite = () => {
            resolve(
              result === 'success'
                ? HttpResponse.json(shop(shopA, 'Saved A', 2))
                : HttpResponse.json(
                    { status: 503, code: 'UNAVAILABLE' },
                    { status: 503 },
                  ),
            )
            markComplete?.()
          }
        })
      }),
    )
    render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

    const name = await screen.findByRole('textbox', { name: 'Name' })
    await user.clear(name)
    await user.type(name, 'Draft A')
    await user.click(screen.getByRole('button', { name: 'Save shop' }))
    await writeStarted

    await user.selectOptions(
      screen.getByRole('combobox', { name: 'Workspace' }),
      'shops',
    )
    await screen.findByRole('heading', { name: 'Choose a shop' })
    await user.click(
      within(screen.getByRole('navigation', { name: 'Shop pages' })).getByRole(
        'button',
        { name: 'Next' },
      ),
    )
    await user.click(await screen.findByRole('button', { name: /Shop B/ }))
    expect(await screen.findByRole('textbox', { name: 'Name' })).toHaveValue(
      'Shop B',
    )

    releaseWrite?.()
    await writeComplete
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Shop B')
    expect(screen.queryByText('Shop details saved.')).not.toBeInTheDocument()
  },
)

it('locks the profile after the server denies a write', async () => {
  const user = userEvent.setup()
  let writeDenied = false
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json(capabilities({ shopWrite: !writeDenied })),
    ),
    http.put('*/api/ecommerce/shops/:id', () => {
      writeDenied = true

      return HttpResponse.json(
        { status: 403, code: 'FORBIDDEN' },
        { status: 403 },
      )
    }),
  )
  render(<AppProvider initialPath={`/shops/${shopA}/profile`} />)

  const name = await screen.findByRole('textbox', { name: 'Name' })
  await user.clear(name)
  await user.type(name, 'Draft')
  await user.click(screen.getByRole('button', { name: 'Save shop' }))

  expect(
    await screen.findByText(
      'Your write access changed. This profile is read-only.',
    ),
  ).toBeVisible()
  expect(screen.getByRole('textbox', { name: 'Name' })).toBeDisabled()
  expect(
    screen.queryByRole('button', { name: 'Save shop' }),
  ).not.toBeInTheDocument()
})

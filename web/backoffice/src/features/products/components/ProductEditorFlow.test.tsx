import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const owner = '11111111-1111-4111-8111-111111111111'
const shop = '22222222-2222-4222-8222-222222222222'
const productId = '33333333-3333-4333-8333-333333333333'
const categoryId = '44444444-4444-4444-8444-444444444444'
const brandId = '55555555-5555-4555-8555-555555555555'

function productView() {
  return {
    id: productId,
    shopId: shop,
    name: 'Espresso beans',
    slug: 'espresso-beans',
    description: 'Medium roast',
    publicationStatus: 'DRAFT',
    category: {
      id: categoryId,
      name: 'Coffee',
      breadcrumb: ['Food', 'Coffee'],
      status: 'INACTIVE',
      visibility: 'PRIVATE',
      assignable: false,
    },
    brand: {
      id: brandId,
      name: 'Old Roastery',
      status: 'INACTIVE',
      visibility: 'PRIVATE',
      assignable: false,
    },
    version: 2,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: owner,
  }
}

function install(capability: Record<string, boolean> = {}) {
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: owner })),
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({
        platform: false,
        categoryRead: false,
        categoryWrite: false,
        brandRead: false,
        brandWrite: false,
        variantOptionRead: false,
        variantOptionWrite: false,
        shopRegistryRead: false,
        shopProvision: false,
        shopRead: false,
        shopWrite: false,
        inventoryRead: false,
        inventoryWrite: false,
        orderRead: false,
        orderWrite: false,
        afterSalesRead: false,
        afterSalesWrite: false,
        productRead: false,
        productWrite: false,
        catalogLookupRead: false,
        ...capability,
      }),
    ),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'test-token' }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/brands', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'test-token' }),
    ),
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  vi.stubGlobal('scrollTo', vi.fn())
  Object.defineProperty(window, 'scrollTo', {
    configurable: true,
    value: vi.fn(),
  })
  localStorage.clear()
  sessionStorage.clear()
  install({ productRead: true, productWrite: true, catalogLookupRead: true })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('creates a DRAFT Product, follows the canonical response and opens detail', async () => {
  const user = userEvent.setup()
  let body: unknown
  const product = {
    id: productId,
    shopId: shop,
    name: 'Espresso beans',
    slug: 'espresso-beans',
    description: 'Medium roast',
    publicationStatus: 'DRAFT',
    category: {
      id: categoryId,
      name: 'Coffee',
      breadcrumb: ['Food', 'Coffee'],
      status: 'ACTIVE',
      visibility: 'PRIVATE',
      assignable: true,
    },
    brand: null,
    version: 0,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: owner,
  }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [
          { id: categoryId, name: 'Coffee', breadcrumb: ['Food', 'Coffee'] },
        ],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/brands', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', async ({ request }) => {
      body = await request.json()

      return HttpResponse.json(product, { status: 201 })
    }),
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () =>
      HttpResponse.json(product),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Food / Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))

  expect(
    await screen.findByRole('heading', { name: 'Espresso beans' }),
  ).toBeVisible()
  expect(body).toMatchObject({
    name: 'Espresso beans',
    slug: 'espresso-beans',
    categoryId,
    brandId: null,
    description: null,
  })
  expect(screen.getByText('Draft')).toBeVisible()
  expect(screen.getByRole('heading', { name: 'Espresso beans' })).toBeVisible()
})

it('does not request catalog lookup or Product reads for a W-only create denial route', async () => {
  install({ productRead: false, productWrite: true, catalogLookupRead: false })
  let lookupRequests = 0
  let readRequests = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () => {
      lookupRequests++

      return HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      })
    }),
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () => {
      readRequests++

      return HttpResponse.json({}, { status: 200 })
    }),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  expect(
    await screen.findByRole('heading', { name: 'No workspace access' }),
  ).toBeVisible()
  expect(lookupRequests).toBe(0)
  expect(readRequests).toBe(0)
})

it('supports W+L creation without R and does not follow with a forbidden detail read', async () => {
  const user = userEvent.setup()
  install({ productRead: false, productWrite: true, catalogLookupRead: true })
  const product = {
    id: productId,
    shopId: shop,
    name: 'Espresso beans',
    slug: 'espresso-beans',
    description: null,
    publicationStatus: 'DRAFT',
    category: {
      id: categoryId,
      name: 'Coffee',
      breadcrumb: ['Food', 'Coffee'],
      status: 'ACTIVE',
      visibility: 'PRIVATE',
      assignable: true,
    },
    brand: null,
    version: 0,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: owner,
  }
  let detailReads = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [
          { id: categoryId, name: 'Coffee', breadcrumb: ['Food', 'Coffee'] },
        ],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', () =>
      HttpResponse.json(product, { status: 201 }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () => {
      detailReads++

      return HttpResponse.json(product)
    }),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Food / Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(await screen.findByText('Product saved.')).toBeVisible()
  expect(detailReads).toBe(0)
})

it('restores dirty navigation protection when editing after W+L save', async () => {
  const user = userEvent.setup()
  install({ productRead: false, productWrite: true, catalogLookupRead: true })
  const product = {
    ...productView(),
    category: {
      id: categoryId,
      name: 'Coffee',
      breadcrumb: ['Coffee'],
      status: 'ACTIVE',
      visibility: 'PRIVATE',
      assignable: true,
    },
    brand: null,
    version: 0,
    description: null,
  }
  const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [{ id: categoryId, name: 'Coffee', breadcrumb: ['Coffee'] }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', () =>
      HttpResponse.json(product, { status: 201 }),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(await screen.findByText('Product saved.')).toBeVisible()

  await user.type(
    document.querySelector<HTMLTextAreaElement>('#product-description')!,
    'New draft',
  )
  await user.click(screen.getByRole('link', { name: 'Cancel' }))

  expect(confirm).toHaveBeenCalledOnce()
  expect(document.querySelector('#product-description')).toHaveValue(
    'New draft',
  )
})

it('restores dirty navigation protection after suggesting a slug on W+L', async () => {
  const user = userEvent.setup()
  install({ productRead: false, productWrite: true, catalogLookupRead: true })
  const product = {
    ...productView(),
    category: {
      id: categoryId,
      name: 'Coffee',
      breadcrumb: ['Coffee'],
      status: 'ACTIVE',
      visibility: 'PRIVATE',
      assignable: true,
    },
    brand: null,
    version: 0,
    description: null,
  }
  const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [{ id: categoryId, name: 'Coffee', breadcrumb: ['Coffee'] }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', () =>
      HttpResponse.json(product, { status: 201 }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/slug-suggestion', () =>
      HttpResponse.json({ slug: 'suggested-new-slug' }),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(await screen.findByText('Product saved.')).toBeVisible()

  await user.click(screen.getByRole('button', { name: 'Suggest slug' }))
  expect(await screen.findByDisplayValue('suggested-new-slug')).toBeVisible()
  await user.click(screen.getByRole('link', { name: 'Cancel' }))

  expect(confirm).toHaveBeenCalledOnce()
  expect(document.querySelector<HTMLInputElement>('#product-slug')).toHaveValue(
    'suggested-new-slug',
  )
})

it('keeps decomposed description input and counts its NFC value', async () => {
  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await screen.findByRole('textbox', { name: 'Name *' })
  const description = document.querySelector<HTMLTextAreaElement>(
    '#product-description',
  )!
  const canonicalLimit = 'e\u0302\u0301'.repeat(4000)

  fireEvent.change(description, { target: { value: canonicalLimit } })

  expect(description).toHaveValue(canonicalLimit)
  expect(screen.getByText('4000 / 4000 characters')).toBeVisible()
})

it('keeps the draft and recovery controls when reconciliation loses read permission', async () => {
  const user = userEvent.setup()
  const original = productView()
  let detailReads = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () => {
      detailReads++

      return detailReads === 1
        ? HttpResponse.json(original)
        : HttpResponse.json({ status: 403 }, { status: 403 })
    }),
    http.put('*/api/ecommerce/shops/:shopId/products/:id', () =>
      HttpResponse.json({ status: 503 }, { status: 503 }),
    ),
  )

  render(
    <AppProvider initialPath={`/shops/${shop}/products/${productId}/edit`} />,
  )
  const name = await screen.findByRole('textbox', { name: 'Name *' })
  await user.clear(name)
  await user.type(name, 'My retained draft')
  await user.click(screen.getByRole('button', { name: 'Save Product' }))

  expect(
    await screen.findByRole('heading', { name: 'Save result is uncertain' }),
  ).toBeVisible()
  expect(screen.getByRole('textbox', { name: 'Name *' })).toHaveValue(
    'My retained draft',
  )
  expect(
    screen.getByText(
      'Current state could not be checked. Your draft and the uncertain outcome are retained.',
    ),
  ).toBeVisible()
  expect(
    screen.getByText('Your account does not have Product read permission.'),
  ).toBeVisible()
  expect(
    screen.getByRole('button', { name: 'Check current state' }),
  ).toBeVisible()
})

it('keeps inactive references and allows clearing Brand when lookup is unavailable', async () => {
  const user = userEvent.setup()
  install({ productRead: true, productWrite: true, catalogLookupRead: false })
  let lookupRequests = 0
  let updateBody: unknown
  const current = productView()
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () =>
      HttpResponse.json(current),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:id',
      async ({ request }) => {
        updateBody = await request.json()

        return HttpResponse.json({ ...current, brand: null, version: 3 })
      },
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () => {
      lookupRequests++

      return HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      })
    }),
    http.get('*/api/ecommerce/shops/:shopId/catalog/brands', () => {
      lookupRequests++

      return HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      })
    }),
  )

  render(
    <AppProvider initialPath={`/shops/${shop}/products/${productId}/edit`} />,
  )
  expect(await screen.findByRole('textbox', { name: 'Name *' })).toHaveValue(
    'Espresso beans',
  )
  expect(screen.getByRole('combobox', { name: 'Category' })).toBeDisabled()
  await user.click(screen.getByRole('combobox', { name: 'Brand' }))
  await user.click(await screen.findByRole('option', { name: 'None' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  await screen.findByRole('heading', { name: 'Espresso beans' })
  expect(updateBody).toMatchObject({
    categoryId,
    brandId: null,
    expectedVersion: 2,
  })
  expect(lookupRequests).toBe(0)
})

it('requires reviewing the latest Product before retrying a version conflict', async () => {
  const user = userEvent.setup()
  const original = productView()
  const latest = { ...original, name: 'Server update', version: 3 }
  let current = original
  let updateCount = 0
  let latestReads = 0
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () => {
      latestReads++

      return HttpResponse.json(latestReads === 1 ? original : current)
    }),
    http.put('*/api/ecommerce/shops/:shopId/products/:id', () => {
      updateCount++
      if (updateCount === 1) {
        current = latest

        return HttpResponse.json(
          {
            type: 'about:blank',
            code: 'PRODUCT_VERSION_CONFLICT',
            status: 409,
            title: 'Conflict',
            detail: 'The Product has changed.',
          },
          { status: 409 },
        )
      }
      current = { ...latest, name: 'My reviewed edit', version: 4 }

      return HttpResponse.json(current)
    }),
  )

  render(
    <AppProvider initialPath={`/shops/${shop}/products/${productId}/edit`} />,
  )
  const name = await screen.findByRole('textbox', { name: 'Name *' })
  await user.clear(name)
  await user.type(name, 'My reviewed edit')
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(
    await screen.findByRole('heading', {
      name: 'Product changed on the server',
    }),
  ).toBeVisible()
  expect(
    screen.getByText((content) => content.includes('Server update')),
  ).toBeVisible()
  expect(
    screen.getByText((content) => content.includes('My reviewed edit')),
  ).toBeVisible()
  expect(updateCount).toBe(1)
  await user.click(
    screen.getByRole('button', { name: 'Retry reviewed changes' }),
  )
  expect(
    await screen.findByRole('heading', { name: 'My reviewed edit' }),
  ).toBeVisible()
  expect(updateCount).toBe(2)
})

it('keeps an uncertain create outcome and never retries POST automatically', async () => {
  const user = userEvent.setup()
  let createCount = 0
  let recoveryQuery = ''
  const candidate = productView()
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [
          { id: categoryId, name: 'Coffee', breadcrumb: ['Food', 'Coffee'] },
        ],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/brands', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', () => {
      createCount++

      return HttpResponse.json(
        { code: 'UNAVAILABLE', status: 503, title: 'Unavailable' },
        { status: 503 },
      )
    }),
    http.get('*/api/ecommerce/shops/:shopId/products', ({ request }) => {
      recoveryQuery = new URL(request.url).search

      return HttpResponse.json({
        content: [candidate],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 1,
      })
    }),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Food / Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(
    await screen.findByRole('heading', { name: 'Save result is uncertain' }),
  ).toBeVisible()
  expect(
    await screen.findByText(/Possible match: Espresso beans/),
  ).toBeVisible()
  expect(recoveryQuery).toContain('slug=espresso-beans')
  expect(recoveryQuery).not.toContain('categoryId')
  expect(recoveryQuery).not.toContain('brandId')
  expect([...new URLSearchParams(recoveryQuery).keys()].sort()).toEqual([
    'page',
    'size',
    'slug',
  ])
  expect(createCount).toBe(1)
})

it('does not reconcile or replay an uncertain W+L create without R', async () => {
  const user = userEvent.setup()
  install({ productRead: false, productWrite: true, catalogLookupRead: true })
  let creates = 0
  let recoveryReads = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/catalog/categories', () =>
      HttpResponse.json({
        content: [
          { id: categoryId, name: 'Coffee', breadcrumb: ['Food', 'Coffee'] },
        ],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.post('*/api/ecommerce/shops/:shopId/products', () => {
      creates++

      return HttpResponse.json(
        {
          type: 'about:blank',
          code: 'UNAVAILABLE',
          status: 503,
          title: 'Unavailable',
          detail: 'Unknown outcome.',
        },
        { status: 503 },
      )
    }),
    http.get('*/api/ecommerce/shops/:shopId/products', () => {
      recoveryReads++

      return HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 1,
      })
    }),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/new`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'Name *' }),
    'Espresso beans',
  )
  await user.type(
    document.querySelector<HTMLInputElement>('#product-slug')!,
    'espresso-beans',
  )
  await user.click(screen.getByRole('combobox', { name: 'Category' }))
  await user.click(await screen.findByRole('option', { name: 'Food / Coffee' }))
  await user.click(screen.getByRole('button', { name: 'Save Product' }))
  expect(
    await screen.findByText(/Product read access is unavailable/),
  ).toBeVisible()
  expect(creates).toBe(1)
  expect(recoveryReads).toBe(0)
})

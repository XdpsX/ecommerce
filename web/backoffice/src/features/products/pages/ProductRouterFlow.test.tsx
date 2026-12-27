import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const owner = '11111111-1111-4111-8111-111111111111'
const shop = '22222222-2222-4222-8222-222222222222'
const productId = '33333333-3333-4333-8333-333333333333'
const categoryId = '44444444-4444-4444-8444-444444444444'
const otherShopId = '55555555-5555-4555-8555-555555555555'

function install(capability: Record<string, boolean> = {}) {
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/gallery', () =>
      HttpResponse.json({
        productId,
        version: 1,
        entries: [],
        clearedSkuImageCount: 0,
      }),
    ),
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
  )
}

const summary = {
  id: productId,
  shopId: shop,
  name: 'Espresso beans',
  slug: 'espresso-beans',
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

beforeEach(async () => {
  await i18n.changeLanguage('en')
  vi.stubGlobal('scrollTo', vi.fn())
  Object.defineProperty(window, 'scrollTo', {
    configurable: true,
    value: vi.fn(),
  })
  localStorage.clear()
  sessionStorage.clear()
  install({ productRead: true })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('loads a bookmarked list filter and renders a read-only DRAFT product', async () => {
  let requested = ''
  let lookupRequests = 0
  server.use(
    http.get(
      '*/api/ecommerce/shops/:shopId/products',
      ({ request, params }) => {
        requested = `${String(params.shopId)}:${new URL(request.url).search}`

        return HttpResponse.json({
          content: [summary],
          totalElements: 21,
          totalPages: 2,
          number: 1,
          size: 20,
        })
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
    <AppProvider
      initialPath={`/shops/${shop}/products?page=1&q=espresso&sortBy=name&sortDirection=asc`}
    />,
  )

  expect(await screen.findByRole('heading', { name: 'Products' })).toBeVisible()
  expect(await screen.findByText('Espresso beans')).toBeVisible()
  expect(screen.getByText('Draft')).toBeVisible()
  expect(
    screen.queryByRole('button', { name: /new product/i }),
  ).not.toBeInTheDocument()
  await waitFor(() => {
    expect(requested).toContain(`${shop}:`)
    expect(requested).toContain('page=1')
    expect(requested).toContain('q=espresso')
    expect(requested).toContain('sortBy=name')
  })
  expect(lookupRequests).toBe(0)
})

it('does not request Product data when read capability is absent', async () => {
  install({ productRead: false, productWrite: true })
  let requests = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products', () => {
      requests++

      return HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      })
    }),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products`} />)

  expect(
    await screen.findByRole('heading', { name: 'No workspace access' }),
  ).toBeVisible()
  expect(requests).toBe(0)
})

it('shows scoped Product detail and distinguishes a Shop-scoped not-found', async () => {
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:id', ({ params }) => {
      if (params.id !== productId)
        return HttpResponse.json(
          { code: 'NOT_FOUND', status: 404, title: 'Not Found' },
          { status: 404 },
        )

      return HttpResponse.json({
        ...summary,
        description: 'Medium roast coffee.',
      })
    }),
  )

  const rendered = render(
    <AppProvider initialPath={`/shops/${shop}/products/${productId}`} />,
  )
  expect(
    await screen.findByRole('heading', { name: 'Espresso beans' }),
  ).toBeVisible()
  expect(screen.getByText('Medium roast coffee.')).toBeVisible()
  expect(screen.getByText('Food / Coffee')).toBeVisible()
  expect(
    screen.queryByRole('button', { name: /edit product/i }),
  ).not.toBeInTheDocument()

  rendered.unmount()
  render(<AppProvider initialPath={`/shops/${shop}/products/${categoryId}`} />)
  expect(
    await screen.findByRole('heading', { name: 'Product not found' }),
  ).toBeVisible()
})

it('preserves list filters when opening a Product and returning to the list', async () => {
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products', () =>
      HttpResponse.json({
        content: [summary],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () =>
      HttpResponse.json({ ...summary, description: null }),
    ),
  )

  render(
    <AppProvider
      initialPath={`/shops/${shop}/products?q=espresso&sortBy=name&sortDirection=asc`}
    />,
  )

  await screen.findByRole('link', { name: 'Espresso beans' })
  fireEvent.click(screen.getByRole('link', { name: 'Espresso beans' }))
  expect(
    await screen.findByRole('heading', { name: 'Espresso beans' }),
  ).toBeVisible()
  const preservedListLink = screen
    .getAllByRole('link', { name: 'Products' })
    .find((link) => link.getAttribute('href')?.includes('q=espresso'))
  expect(preservedListLink).toBeDefined()
  fireEvent.click(preservedListLink!)
  expect(
    await screen.findByRole('link', { name: 'Espresso beans' }),
  ).toBeVisible()
  expect(
    screen.getByRole('textbox', { name: 'Search name or slug' }),
  ).toHaveValue('espresso')
})

it('shows a permission error without treating it as not-found', async () => {
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:id', () =>
      HttpResponse.json(
        { code: 'FORBIDDEN', status: 403, title: 'Forbidden' },
        { status: 403 },
      ),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/${productId}`} />)
  expect(
    await screen.findByRole('heading', { name: 'You cannot view Products' }),
  ).toBeVisible()
  expect(screen.getByRole('alert')).toHaveTextContent(
    'Your account does not have Product read permission.',
  )
})

it('keeps an off-page selected Shop visible from Product routes', async () => {
  install({ shopRead: true, productRead: true })
  const selectedShop = {
    id: shop,
    ownerId: owner,
    name: 'Selected Shop A',
    slug: 'selected-shop-a',
    description: null,
    currency: 'VND',
    status: 'PENDING',
    visibility: 'PRIVATE',
    version: 0,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: owner,
  }
  const otherShop = { ...selectedShop, id: otherShopId, name: 'Other Shop' }
  server.use(
    http.get('*/api/ecommerce/shops', () =>
      HttpResponse.json({
        content: [otherShop],
        totalElements: 21,
        totalPages: 2,
        number: 0,
        size: 20,
      }),
    ),
    http.get('*/api/ecommerce/shops/:id', () =>
      HttpResponse.json(selectedShop),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products`} />)

  expect(
    await screen.findByRole('heading', { name: 'No Products yet' }),
  ).toBeVisible()
  expect(screen.getByRole('link', { name: 'Products' })).toBeVisible()
  expect(screen.getByRole('combobox', { name: 'Workspace' })).toHaveValue(shop)
  expect(
    screen.getByRole('option', { name: 'Selected Shop A' }),
  ).toBeInTheDocument()
})

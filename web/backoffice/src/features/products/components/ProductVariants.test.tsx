import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const owner = '11111111-1111-4111-8111-111111111111'
const shop = '22222222-2222-4222-8222-222222222222'
const product = '33333333-3333-4333-8333-333333333333'
const option = '44444444-4444-4444-8444-444444444444'
const value = '55555555-5555-4555-8555-555555555555'

function install(capabilities: {
  productRead: boolean
  productWrite: boolean
  catalogLookupRead: boolean
}) {
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/gallery', () =>
      HttpResponse.json({
        productId: product,
        version: 1,
        entries: [],
        clearedSkuImageCount: 0,
      }),
    ),
    http.get('*/bff/session', () => HttpResponse.json({ subject: owner })),
    http.get('*/api/ecommerce/shops/:shopId', () =>
      HttpResponse.json({
        id: shop,
        ownerId: owner,
        name: 'Shop',
        slug: 'shop',
        status: 'ACTIVE',
        visibility: 'PUBLIC',
        currency: 'VND',
        version: 1,
        createdAt: '2026-12-25T00:00:00Z',
        createdBy: owner,
        updatedAt: '2026-12-25T00:00:00Z',
        updatedBy: owner,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 100,
      }),
    ),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }),
    ),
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
        shopRead: true,
        shopWrite: true,
        productRead: capabilities.productRead,
        productWrite: capabilities.productWrite,
        catalogLookupRead: capabilities.catalogLookupRead,
      }),
    ),
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
  sessionStorage.clear()
  vi.stubGlobal('scrollTo', vi.fn())
  install({ productRead: true, productWrite: true, catalogLookupRead: true })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('saves dimensions and creates only the selected SKU combination', async () => {
  const user = userEvent.setup()
  let configured = false
  let batchBody: unknown
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'COFFEE-RED',
    combinationKey: `${option}=${value}`,
    selections: [
      {
        optionId: option,
        optionCode: 'COLOR',
        optionName: 'Color',
        valueId: value,
        valueCode: 'RED',
        valueName: 'Red',
        active: true,
      },
    ],
    barcode: '0001',
    status: 'INACTIVE',
    basePrice: null,
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: null,
    saleState: 'NONE',
    compatible: true,
    version: 2,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: configured ? 2 : 1,
        createdAt: '2026-12-25T00:00:00Z',
        createdBy: owner,
        updatedAt: '2026-12-25T00:00:00Z',
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({
        productId: product,
        version: configured ? 2 : 1,
        options: configured
          ? [
              {
                id: option,
                code: 'COLOR',
                name: 'Color',
                status: 'ACTIVE',
                position: 0,
              },
            ]
          : [],
      }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/options',
      async ({ request }) => {
        const body = (await request.json()) as { optionIds: string[] }
        configured = body.optionIds.includes(option)

        return HttpResponse.json({
          productId: product,
          version: 2,
          options: [
            {
              id: option,
              code: 'COLOR',
              name: 'Color',
              status: 'ACTIVE',
              position: 0,
            },
          ],
        })
      },
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () =>
      HttpResponse.json({
        content: [{ id: option, code: 'COLOR', name: 'Color' }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 100,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/catalog/variant-options/:optionId/values',
      () =>
        HttpResponse.json({
          content: [{ id: value, code: 'RED', name: 'Red' }],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 100,
        }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: configured ? [sku] : [],
        totalElements: configured ? 1 : 0,
        totalPages: configured ? 1 : 0,
        number: 0,
        size: 20,
        version: configured ? 2 : 1,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.post(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/batch',
      async ({ request }) => {
        batchBody = await request.json()

        return HttpResponse.json(
          { content: [sku], version: 2, asOf: '2026-12-25T00:00:00Z' },
          { status: 201 },
        )
      },
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('checkbox', { name: 'Color' }))
  await user.click(screen.getByRole('button', { name: 'Save dimensions' }))
  await user.type(
    await screen.findByRole('textbox', { name: 'SKU code' }),
    'coffee-red',
  )
  await user.type(screen.getByRole('textbox', { name: 'Barcode' }), '0001')
  await user.selectOptions(
    screen.getByRole('combobox', { name: 'Color' }),
    value,
  )
  await user.click(screen.getByRole('button', { name: 'Create selected SKUs' }))
  expect(await screen.findByText('COFFEE-RED')).toBeInTheDocument()
  expect(batchBody).toEqual({
    expectedVersion: 2,
    items: [
      {
        code: 'COFFEE-RED',
        barcode: '0001',
        selections: [{ optionId: option, valueId: value }],
      },
    ],
  })
})

it('allows a write-only owner to create a simple SKU without Product or lookup GETs', async () => {
  const user = userEvent.setup()
  let productGets = 0
  let lookupGets = 0
  install({ productRead: false, productWrite: true, catalogLookupRead: false })
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () => {
      productGets++

      return HttpResponse.json({})
    }),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/options',
      () => {
        productGets++

        return HttpResponse.json({})
      },
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () => {
      productGets++

      return HttpResponse.json({})
    }),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () => {
      lookupGets++

      return HttpResponse.json({})
    }),
    http.post(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/batch',
      async ({ request }) => {
        const body = (await request.json()) as {
          items: Array<{ code: string }>
        }

        return HttpResponse.json(
          {
            content: [
              {
                id: '77777777-7777-4777-8777-777777777777',
                shopId: shop,
                productId: product,
                code: body.items[0]?.code ?? '',
                combinationKey: '',
                selections: [],
                barcode: null,
                status: 'INACTIVE',
                basePrice: null,
                salePrice: null,
                saleStartsAt: null,
                saleEndsAt: null,
                effectivePrice: null,
                saleState: 'NONE',
                compatible: true,
                version: 1,
                currency: 'VND',
                asOf: '2026-12-25T00:00:00Z',
                createdAt: '2026-12-25T00:00:00Z',
                createdBy: owner,
                updatedAt: '2026-12-25T00:00:00Z',
                updatedBy: owner,
              },
            ],
            version: 1,
            asOf: '2026-12-25T00:00:00Z',
          },
          { status: 201 },
        )
      },
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/price',
      () =>
        HttpResponse.json({
          id: '77777777-7777-4777-8777-777777777777',
          shopId: shop,
          productId: product,
          code: 'SKU SIMPLE-1',
          combinationKey: '',
          selections: [],
          barcode: null,
          status: 'INACTIVE',
          basePrice: '120',
          salePrice: null,
          saleStartsAt: null,
          saleEndsAt: null,
          effectivePrice: '120',
          saleState: 'NONE',
          compatible: true,
          version: 2,
          currency: 'VND',
          asOf: '2026-12-25T00:00:00Z',
          createdAt: '2026-12-25T00:00:00Z',
          createdBy: owner,
          updatedAt: '2026-12-25T00:00:00Z',
          updatedBy: owner,
        }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      () =>
        HttpResponse.json({
          id: '77777777-7777-4777-8777-777777777777',
          shopId: shop,
          productId: product,
          code: 'SKU SIMPLE-1',
          combinationKey: '',
          selections: [],
          barcode: null,
          status: 'ACTIVE',
          basePrice: '120',
          salePrice: null,
          saleStartsAt: null,
          saleEndsAt: null,
          effectivePrice: '120',
          saleState: 'NONE',
          compatible: true,
          version: 3,
          currency: 'VND',
          asOf: '2026-12-25T00:00:00Z',
          createdAt: '2026-12-25T00:00:00Z',
          createdBy: owner,
          updatedAt: '2026-12-25T00:00:00Z',
          updatedBy: owner,
        }),
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.type(
    await screen.findByRole('textbox', { name: 'SKU code' }),
    'simple-1',
  )
  await user.click(screen.getByRole('button', { name: 'Create selected SKUs' }))
  expect(await screen.findByText('SKU SIMPLE-1')).toBeInTheDocument()
  await user.type(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
    '120',
  )
  await user.click(screen.getByRole('button', { name: 'Save complete price' }))
  expect(await screen.findByText(/calculated at/)).toHaveTextContent('120')
  await user.selectOptions(
    screen.getByRole('combobox', { name: 'Status' }),
    'ACTIVE',
  )
  await user.click(
    screen.getByRole('button', { name: 'Save status and barcode' }),
  )
  const panel = screen.getByRole('region', { name: 'SKU SKU SIMPLE-1' })
  await waitFor(() =>
    expect(panel.querySelector('span')?.textContent).toBe('Active'),
  )
  expect(productGets).toBe(0)
  expect(lookupGets).toBe(0)
})

it('previews only selected combinations and marks an inactive historical combination as existing', async () => {
  const user = userEvent.setup()
  const blue = '88888888-8888-4888-8888-888888888888'
  const redKey = `${option}=${value}`
  const redSku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'COLOR-RED',
    combinationKey: redKey,
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: null,
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: null,
    saleState: 'NONE',
    compatible: true,
    version: 1,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: 1,
        createdAt: '2026-12-25T00:00:00Z',
        createdBy: owner,
        updatedAt: '2026-12-25T00:00:00Z',
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({
        productId: product,
        version: 1,
        options: [
          {
            id: option,
            code: 'COLOR',
            name: 'Color',
            status: 'ACTIVE',
            position: 0,
          },
        ],
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [redSku],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 100,
        version: 1,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.post(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/combinations/lookup',
      async ({ request }) => {
        const { combinationKeys } = (await request.json()) as {
          combinationKeys: string[]
        }

        return HttpResponse.json(
          combinationKeys.includes(redKey) ? [redSku] : [],
        )
      },
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () =>
      HttpResponse.json({
        content: [{ id: option, code: 'COLOR', name: 'Color' }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 100,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/catalog/variant-options/:optionId/values',
      () =>
        HttpResponse.json({
          content: [
            { id: value, code: 'RED', name: 'Red' },
            { id: blue, code: 'BLUE', name: 'Blue' },
          ],
          totalElements: 2,
          totalPages: 1,
          number: 0,
          size: 100,
        }),
    ),
  )

  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('checkbox', { name: 'Red' }))
  await user.click(screen.getByRole('checkbox', { name: 'Blue' }))
  await user.click(screen.getByRole('button', { name: 'Preview combinations' }))
  expect(
    await screen.findByText(/Already exists: COLOR-RED/),
  ).toBeInTheDocument()
  const blueRow = screen.getByRole('checkbox', { name: /Color: Blue/ })
  await user.click(blueRow)
  await user.click(
    screen.getByRole('button', { name: 'Add selected new combinations (1)' }),
  )
  expect(screen.getByRole('textbox', { name: 'SKU code' })).toBeInTheDocument()
})

it('keeps unsaved barcode text when a successful price save advances the SKU version', async () => {
  const user = userEvent.setup()
  let version = 1
  let rowVisible = true
  let detailsBody: unknown
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'SIMPLE-1',
    combinationKey: '',
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: null,
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: null,
    saleState: 'NONE',
    compatible: true,
    version,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version,
        createdAt: sku.createdAt,
        createdBy: owner,
        updatedAt: sku.updatedAt,
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({ productId: product, version, options: [] }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: rowVisible
          ? [
              {
                ...sku,
                version,
                basePrice: version > 1 ? '100' : null,
                effectivePrice: version > 1 ? '100' : null,
              },
            ]
          : [],
        totalElements: rowVisible ? 1 : 0,
        totalPages: 1,
        number: 0,
        size: 20,
        version,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/price',
      async ({ request }) => {
        const body = (await request.json()) as { expectedVersion: number }
        expect(body.expectedVersion).toBe(1)
        version = 2

        return HttpResponse.json({
          ...sku,
          version,
          basePrice: '100',
          effectivePrice: '100',
        })
      },
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      async ({ request }) => {
        detailsBody = await request.json()
        version = 3

        return HttpResponse.json({
          ...sku,
          version,
          barcode: 'DRAFT-BARCODE',
          basePrice: '100',
        })
      },
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('button', { name: 'SIMPLE-1' }))
  await user.type(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1)!,
    'draft-barcode',
  )
  rowVisible = false
  window.dispatchEvent(new Event('focus'))
  await waitFor(() =>
    expect(
      screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1),
    ).toHaveValue('draft-barcode'),
  )
  vi.stubGlobal(
    'confirm',
    vi.fn(() => false),
  )
  await user.click(screen.getByRole('button', { name: 'SIMPLE-1' }))
  expect(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1),
  ).toHaveValue('draft-barcode')
  await user.type(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
    '100',
  )
  await user.click(screen.getByRole('button', { name: 'Save complete price' }))
  expect(await screen.findByText('SKU saved.')).toBeInTheDocument()
  expect(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1),
  ).toHaveValue('draft-barcode')
  await user.click(
    screen.getByRole('button', { name: 'Save status and barcode' }),
  )
  await waitFor(() =>
    expect(detailsBody).toEqual({
      expectedVersion: 2,
      barcode: 'draft-barcode',
      status: 'INACTIVE',
    }),
  )
})

it('removes an inactive configured dimension and saves with its draft baseline version', async () => {
  const user = userEvent.setup()
  let optionReads = 0
  let expectedVersion = -1
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: optionReads > 1 ? 2 : 1,
        createdAt: '2026-12-25T00:00:00Z',
        createdBy: owner,
        updatedAt: '2026-12-25T00:00:00Z',
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/options',
      () => {
        optionReads++

        return HttpResponse.json({
          productId: product,
          version: optionReads > 1 ? 2 : 1,
          options: [
            {
              id: option,
              code: 'COLOR',
              name: 'Color',
              status: 'INACTIVE',
              position: 0,
            },
          ],
        })
      },
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
        version: optionReads > 1 ? 2 : 1,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 100,
      }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/options',
      async ({ request }) => {
        const body = (await request.json()) as {
          expectedVersion: number
          optionIds: string[]
        }
        expectedVersion = body.expectedVersion

        return HttpResponse.json({
          productId: product,
          version: 3,
          options: [],
        })
      },
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(
    await screen.findByRole('button', { name: 'Remove dimension' }),
  )
  expect(screen.getByText('Product version 1')).toBeInTheDocument()
  optionReads = 1
  window.dispatchEvent(new Event('focus'))
  await screen.findByText('Product version 2')
  await user.click(screen.getByRole('button', { name: 'Save dimensions' }))
  await waitFor(() => expect(expectedVersion).toBe(1))
})

it('shows all original, draft, and latest price fields before an explicit retry', async () => {
  const user = userEvent.setup()
  const startsAt = '2026-12-25T00:00:00Z'
  const endsAt = '2026-12-31T00:00:00Z'
  let attempts = 0
  let retryBody: unknown
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'SCHEDULED-1',
    combinationKey: '',
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: '100',
    salePrice: '50',
    saleStartsAt: startsAt,
    saleEndsAt: endsAt,
    effectivePrice: '50',
    saleState: 'ACTIVE',
    compatible: true,
    version: 1,
    currency: 'VND',
    asOf: startsAt,
    createdAt: startsAt,
    createdBy: owner,
    updatedAt: startsAt,
    updatedBy: owner,
  }
  const latest = { ...sku, version: 2, basePrice: '150', salePrice: '100' }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: 1,
        createdAt: startsAt,
        createdBy: owner,
        updatedAt: startsAt,
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({ productId: product, version: 1, options: [] }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [sku],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
        version: 1,
        asOf: startsAt,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      () => HttpResponse.json(latest),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/price',
      async ({ request }) => {
        const body = (await request.json()) as Record<string, unknown>
        attempts++
        if (attempts === 1) {
          return HttpResponse.json(
            {
              type: 'about:blank',
              title: 'Conflict',
              status: 409,
              detail: 'Product version conflict',
              code: 'PRODUCT_VERSION_CONFLICT',
            },
            { status: 409 },
          )
        }
        retryBody = body

        return HttpResponse.json({
          ...latest,
          ...body,
          version: 3,
          effectivePrice: '50',
        })
      },
    ),
  )
  vi.stubGlobal(
    'confirm',
    vi.fn(() => true),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('button', { name: 'SCHEDULED-1' }))
  const base = screen.getByRole('textbox', { name: 'Base price (whole VND)' })
  await user.clear(base)
  await user.type(base, '120')
  await user.click(screen.getByRole('button', { name: 'Save complete price' }))
  await user.click(
    await screen.findByRole('button', { name: 'Check current state' }),
  )
  expect(
    await screen.findByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('100 / 50')
  expect(
    screen.getByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('120 / 50')
  expect(
    screen.getByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('150 / 100')
  await user.click(
    screen.getByRole('button', { name: 'Retry reviewed changes' }),
  )
  await waitFor(() =>
    expect(retryBody).toEqual({
      expectedVersion: 2,
      basePrice: '120',
      salePrice: '50',
      saleStartsAt: startsAt,
      saleEndsAt: endsAt,
    }),
  )
})

it('reconciles option configuration conflicts and retries with the reviewed version', async () => {
  const user = userEvent.setup()
  const otherOption = '77777777-7777-4777-8777-777777777777'
  const expectedVersions: number[] = []
  let attempts = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: 1,
        createdAt: '2026-12-25T00:00:00Z',
        createdBy: owner,
        updatedAt: '2026-12-25T00:00:00Z',
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({
        productId: product,
        version: attempts ? 2 : 1,
        options: attempts
          ? [
              {
                id: otherOption,
                code: 'SIZE',
                name: 'Size',
                status: 'ACTIVE',
                position: 0,
              },
            ]
          : [],
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
        version: 1,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/catalog/variant-options', () =>
      HttpResponse.json({
        content: [{ id: option, code: 'COLOR', name: 'Color' }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 100,
      }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/options',
      async ({ request }) => {
        const body = (await request.json()) as { expectedVersion: number }
        expectedVersions.push(body.expectedVersion)
        attempts++

        return attempts === 1
          ? HttpResponse.json(
              { code: 'PRODUCT_VERSION_CONFLICT' },
              { status: 409 },
            )
          : HttpResponse.json({
              productId: product,
              version: 3,
              options: [
                {
                  id: otherOption,
                  code: 'SIZE',
                  name: 'Size',
                  status: 'ACTIVE',
                  position: 0,
                },
                {
                  id: option,
                  code: 'COLOR',
                  name: 'Color',
                  status: 'ACTIVE',
                  position: 1,
                },
              ],
            })
      },
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('checkbox', { name: 'Color' }))
  await user.click(screen.getByRole('button', { name: 'Save dimensions' }))
  await user.click(
    await screen.findByRole('button', { name: 'Check current state' }),
  )
  expect(await screen.findByText(/Dimensions — original:/)).toBeInTheDocument()
  await user.click(
    screen.getByRole('button', { name: 'Retry with current version' }),
  )
  await waitFor(() => expect(expectedVersions).toEqual([1, 2]))
})

it('preserves price draft and requires explicit review when a detail retry sees newer prices', async () => {
  const user = userEvent.setup()
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'REVIEW-1',
    combinationKey: '',
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: '100',
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: '100',
    saleState: 'NONE',
    compatible: true,
    version: 1,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  const latest = { ...sku, version: 2, basePrice: '250', effectivePrice: '250' }
  const detailVersions: number[] = []
  let priceBody: unknown
  let detailAttempts = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: 1,
        createdAt: sku.createdAt,
        createdBy: owner,
        updatedAt: sku.updatedAt,
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({ productId: product, version: 1, options: [] }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [sku],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
        version: 1,
        asOf: sku.asOf,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      () => HttpResponse.json(latest),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      async ({ request }) => {
        const body = (await request.json()) as { expectedVersion: number }
        detailVersions.push(body.expectedVersion)
        detailAttempts++

        return detailAttempts === 1
          ? HttpResponse.json(
              { code: 'PRODUCT_VERSION_CONFLICT' },
              { status: 409 },
            )
          : HttpResponse.json({
              ...latest,
              id: sku.id,
              version: 3,
              barcode: 'NEW',
            })
      },
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/price',
      async ({ request }) => {
        priceBody = await request.json()

        return HttpResponse.json({
          ...latest,
          id: sku.id,
          version: 4,
          basePrice: '150',
          effectivePrice: '150',
        })
      },
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('button', { name: 'REVIEW-1' }))
  await user.clear(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
  )
  await user.type(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
    '150',
  )
  await user.type(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1)!,
    'NEW',
  )
  await user.click(
    screen.getByRole('button', { name: 'Save status and barcode' }),
  )
  await user.click(
    await screen.findByRole('button', { name: 'Check current state' }),
  )
  await user.click(
    await screen.findByRole('button', { name: 'Retry reviewed changes' }),
  )
  expect(
    await screen.findByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('100')
  expect(
    screen.getByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('150')
  expect(
    screen.getByText(/Prices \(base \/ sale \/ starts \/ ends\)/),
  ).toHaveTextContent('250')
  expect(
    screen.getByRole('button', { name: 'Save complete price' }),
  ).toBeDisabled()
  await user.click(screen.getByRole('button', { name: 'Keep my price draft' }))
  await user.click(screen.getByRole('button', { name: 'Save complete price' }))
  await waitFor(() =>
    expect(priceBody).toEqual({
      expectedVersion: 3,
      basePrice: '150',
      salePrice: null,
      saleStartsAt: null,
      saleEndsAt: null,
    }),
  )
  expect(screen.getByText(/calculated at/)).toHaveTextContent('150')
  expect(detailVersions).toEqual([1, 2])
})

it('retries the failed price operation after using the latest SKU following a details conflict', async () => {
  const user = userEvent.setup()
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'RETRY-PRICE',
    combinationKey: '',
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: '100',
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: '100',
    saleState: 'NONE',
    compatible: true,
    version: 1,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  let reads = 0
  let detailCalls = 0
  let priceCalls = 0
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version: 1,
        createdAt: sku.createdAt,
        createdBy: owner,
        updatedAt: sku.updatedAt,
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({ productId: product, version: 1, options: [] }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: [sku],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
        version: 1,
        asOf: sku.asOf,
      }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      () =>
        HttpResponse.json({
          ...sku,
          version: ++reads + 1,
          basePrice: reads > 1 ? '200' : '150',
          effectivePrice: reads > 1 ? '200' : '150',
        }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId',
      () => {
        detailCalls++

        return HttpResponse.json(
          { code: 'PRODUCT_VERSION_CONFLICT' },
          { status: 409 },
        )
      },
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/price',
      () =>
        ++priceCalls === 1
          ? HttpResponse.json(
              { code: 'PRODUCT_VERSION_CONFLICT' },
              { status: 409 },
            )
          : HttpResponse.json({
              ...sku,
              version: 4,
              basePrice: '120',
              effectivePrice: '120',
            }),
    ),
  )
  vi.stubGlobal(
    'confirm',
    vi.fn(() => true),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('button', { name: 'RETRY-PRICE' }))
  await user.type(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1)!,
    'NEW',
  )
  await user.click(
    screen.getByRole('button', { name: 'Save status and barcode' }),
  )
  await user.click(
    await screen.findByRole('button', { name: 'Check current state' }),
  )
  await user.click(
    await screen.findByRole('button', { name: 'Use current SKU' }),
  )
  expect(screen.getByText(/calculated at/)).toHaveTextContent('150')
  await user.clear(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
  )
  await user.type(
    screen.getByRole('textbox', { name: 'Base price (whole VND)' }),
    '120',
  )
  await user.click(screen.getByRole('button', { name: 'Save complete price' }))
  await user.click(
    await screen.findByRole('button', { name: 'Check current state' }),
  )
  await user.click(
    screen.getByRole('button', { name: 'Retry reviewed changes' }),
  )
  await waitFor(() => expect(priceCalls).toBe(2))
  expect(detailCalls).toBe(1)
})

it('saves a gallery selection without dropping unsaved details or price', async () => {
  const user = userEvent.setup()
  let version = 1
  const rowVisible = true
  let imageBody: unknown
  const sku = {
    id: '66666666-6666-4666-8666-666666666666',
    shopId: shop,
    productId: product,
    code: 'SIMPLE-1',
    combinationKey: '',
    selections: [],
    barcode: null,
    status: 'INACTIVE',
    basePrice: null,
    salePrice: null,
    saleStartsAt: null,
    saleEndsAt: null,
    effectivePrice: null,
    saleState: 'NONE',
    compatible: true,
    version,
    currency: 'VND',
    asOf: '2026-12-25T00:00:00Z',
    createdAt: '2026-12-25T00:00:00Z',
    createdBy: owner,
    updatedAt: '2026-12-25T00:00:00Z',
    updatedBy: owner,
  }
  server.use(
    http.get('*/api/ecommerce/shops/:shopId/products/:productId', () =>
      HttpResponse.json({
        id: product,
        shopId: shop,
        name: 'Coffee',
        slug: 'coffee',
        description: null,
        publicationStatus: 'DRAFT',
        category: {
          id: option,
          name: 'Coffee',
          breadcrumb: ['Coffee'],
          status: 'ACTIVE',
          visibility: 'PRIVATE',
          assignable: true,
        },
        brand: null,
        version,
        createdAt: sku.createdAt,
        createdBy: owner,
        updatedAt: sku.updatedAt,
        updatedBy: owner,
        priceRange: null,
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/options', () =>
      HttpResponse.json({ productId: product, version, options: [] }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/skus', () =>
      HttpResponse.json({
        content: rowVisible
          ? [
              {
                ...sku,
                version,
                basePrice: version > 1 ? '100' : null,
                effectivePrice: version > 1 ? '100' : null,
              },
            ]
          : [],
        totalElements: rowVisible ? 1 : 0,
        totalPages: 1,
        number: 0,
        size: 20,
        version,
        asOf: '2026-12-25T00:00:00Z',
      }),
    ),
    http.get('*/api/ecommerce/shops/:shopId/products/:productId/gallery', () =>
      HttpResponse.json({
        productId: product,
        version,
        entries: [
          {
            id: option,
            mediaId: value,
            position: 0,
            skuReferenceCount: 0,
            image: {
              id: value,
              url: 'https://example.test/image',
              thumbnailUrl: 'https://example.test/thumb',
              previewUrl: 'https://example.test/preview',
            },
          },
        ],
        clearedSkuImageCount: 0,
      }),
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/skus/:skuId/image',
      async ({ request }) => {
        imageBody = await request.json()
        version = 2

        return HttpResponse.json({
          ...sku,
          version,
          imageGalleryEntryId: option,
        })
      },
    ),
  )
  render(<AppProvider initialPath={`/shops/${shop}/products/${product}`} />)
  await user.click(await screen.findByRole('button', { name: 'SIMPLE-1' }))
  await user.type(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1)!,
    'draft-barcode',
  )
  const price = screen.getByRole('textbox', { name: 'Base price (whole VND)' })
  await user.type(price, '150')
  await user.selectOptions(
    screen.getByRole('combobox', { name: 'SKU image' }),
    option,
  )
  await user.click(screen.getByRole('button', { name: 'Save SKU image' }))
  expect(await screen.findByText('SKU image saved.')).toBeInTheDocument()
  expect(imageBody).toEqual({ expectedVersion: 1, galleryEntryId: option })
  expect(price).toHaveValue('150')
  expect(
    screen.getAllByRole('textbox', { name: 'Barcode' }).at(-1),
  ).toHaveValue('draft-barcode')
})

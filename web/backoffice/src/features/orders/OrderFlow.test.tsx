import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { advanceSessionGeneration } from '@/shared/api/client'
import type { OrderDetail, OrderReceipt } from '@/shared/api/generated/model'
import { confirmPendingNavigation } from '@/shared/lib/navigationGuard'
import { server } from '@/test/server'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const shop = crypto.randomUUID()
const orderId = crypto.randomUUID()
const path = '/shops/' + shop + '/orders'
const api = '*/api/ecommerce' + path
const detail = api + '/' + orderId
const createdAt = '2026-01-02T01:23:00Z'
const initial: OrderDetail = {
  orderId,
  recipientName: 'Ngọc',
  phone: '090000',
  address: 'Hà Nội',
  total: '49949999999950050',
  currency: 'VND',
  status: 'PLACED',
  paymentStatus: 'UNCOLLECTED',
  version: 0,
  createdAt,
  updatedAt: createdAt,
  updatedBy: shop,
  createdBy: shop,
  source: 'BACKOFFICE_API',
  pricedAt: createdAt,
  lines: [
    {
      skuId: crypto.randomUUID(),
      skuCode: 'TEA',
      productId: crypto.randomUUID(),
      productName: 'Tea at checkout',
      selections: [
        {
          optionId: crypto.randomUUID(),
          optionName: 'Size',
          optionCode: 'SIZE',
          valueId: crypto.randomUUID(),
          valueName: 'Large',
          valueCode: 'L',
        },
      ],
      quantity: 2,
      unitPrice: '50',
      lineTotal: '100',
    },
  ],
  timeline: [],
}
let order: OrderDetail
const reads = vi.fn()
type Body = {
  commandId: string
  expectedVersion: number
  reason?: string
  tracking?: string
}
const sends: Body[] = []
function response(
  body: Body,
  action: OrderReceipt['action'],
  status: OrderDetail['status'],
  paymentStatus: OrderDetail['paymentStatus'] = 'UNCOLLECTED',
) {
  const receipt: OrderReceipt = {
    ...body,
    orderId,
    action,
    status,
    paymentStatus,
    resultingVersion: body.expectedVersion + 1,
    actorId: shop,
    createdAt,
  }
  order = {
    ...order,
    status,
    paymentStatus,
    version: receipt.resultingVersion,
    timeline: [...order.timeline, receipt],
  }

  return receipt
}
function fail(status: number, code = 'UNKNOWN_ERROR') {
  return HttpResponse.json(
    { status, code, type: 'about:blank', title: code, detail: code },
    { status },
  )
}
function permissions(orderRead: boolean, orderWrite: boolean) {
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({
        orderRead,
        orderWrite,
        shopRead: false,
        inventoryRead: false,
        productRead: false,
      }),
    ),
  )
}
beforeEach(async () => {
  await i18n.changeLanguage('en')
  vi.stubGlobal('scrollTo', vi.fn())
  order = initial
  sends.length = 0
  reads.mockClear()
  permissions(true, true)
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: shop })),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }),
    ),
    http.get(detail, () => {
      reads()

      return HttpResponse.json(order)
    }),
    http.post(detail + '/:action', async ({ request, params }) => {
      const body = (await request.json()) as Body
      sends.push(body)
      switch (params.action) {
        case 'confirm':
          return HttpResponse.json(response(body, 'CONFIRM', 'CONFIRMED'))
        case 'ship':
          return HttpResponse.json(response(body, 'SHIP', 'SHIPPED'))
        case 'deliver':
          return HttpResponse.json(
            response(body, 'DELIVER', 'DELIVERED', 'COLLECTED'),
          )
        default:
          return HttpResponse.json(
            response(body, 'CANCEL', 'CANCELLED', 'VOIDED'),
          )
      }
    }),
  )
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
async function click(name: string) {
  fireEvent.click(await screen.findByRole('button', { name }))
}
function change(name: string, value: string) {
  fireEvent.change(screen.getByLabelText(name), { target: { value } })
}
function open() {
  render(<AppProvider initialPath={path + '/' + orderId} />)
}
async function done() {
  expect(await screen.findByText(/Action recorded/)).toBeVisible()
  await click('Close')
}
it('processes a whole COD order, keeping snapshots and requiring both attestations', async () => {
  open()
  await click('Confirm order')
  const submit = screen.getByText('Confirm action')
  fireEvent.click(submit)
  fireEvent.click(submit)
  await done()
  expect(sends).toHaveLength(1)
  await click('Record shipment')
  expect(screen.getByText('Confirm action')).toBeDisabled()
  change('Tracking number (optional)', '  parcel-7  ')
  fireEvent.click(screen.getByRole('checkbox'))
  await click('Confirm action')
  await done()
  expect(await screen.findByText(/Handed to transport/)).toHaveTextContent(
    /Failed deliveries/,
  )
  expect(screen.queryByText('Cancel order')).toBeNull()
  expect(screen.getByText(/Carrier remittance/)).toBeVisible()
  await click('Record delivery and COD')
  expect(screen.getByText('Confirm action')).toBeDisabled()
  fireEvent.click(screen.getByRole('checkbox'))
  await click('Confirm action')
  await done()
  expect(
    await screen.findAllByText(/Owner confirmed customer payment/),
  ).not.toHaveLength(0)
  expect(screen.getByText('Size · Large')).toBeVisible()
  expect(screen.getByText('Tea at checkout')).toBeVisible()
  expect(screen.getAllByText(/49,949,999,999,950,050/).length).toBeGreaterThan(
    0,
  )
  expect(sends[1]).toMatchObject({
    handoverConfirmed: true,
    tracking: 'parcel-7',
    expectedVersion: 1,
  })
  expect(sends[2]).toMatchObject({
    deliveryAndCollectionConfirmed: true,
    expectedVersion: 2,
  })
})
it('keeps list filters and oldest-first sorting on return, copies the complete ID, and hides actions for readers', async () => {
  permissions(true, false)
  const copy = vi.fn()
  Object.defineProperty(navigator, 'clipboard', {
    value: { writeText: copy },
    configurable: true,
  })
  let url = ''
  server.use(
    http.get(api, ({ request }) => {
      url = request.url

      return HttpResponse.json({
        content: [initial],
        number: 0,
        size: 20,
        totalPages: 1,
        totalElements: 1,
      })
    }),
  )
  render(
    <AppProvider
      initialPath={path + '?status=PLACED&createdBefore=2026-12-20T00:00:00Z'}
    />,
  )
  expect(await screen.findByText(/Waiting/)).toBeVisible()
  await click('Copy full order ID ' + orderId)
  expect(copy).toHaveBeenCalledWith(orderId)
  fireEvent.click(screen.getByText('Placed at'))
  await waitFor(() => expect(url).toContain('direction=asc'))
  change('Order ID', orderId)
  await click('Apply')
  await waitFor(() => expect(url).toContain('orderId=' + orderId))
  fireEvent.click(screen.getByRole('link', { name: orderId }))
  expect(await screen.findByText('Hà Nội')).toBeVisible()
  expect(screen.queryByText('Confirm order')).toBeNull()
  fireEvent.click(
    within(screen.getByRole('main')).getByRole('link', { name: 'Orders' }),
  )
  expect(await screen.findByLabelText('Order ID')).toHaveValue(orderId)
  expect(url).toContain('status=PLACED')
  expect(url).toContain('createdBefore=')
  expect(url).toContain('direction=asc')
})
it('blocks reads and writes without either right', async () => {
  permissions(false, false)
  open()
  expect(await screen.findByText('No workspace access')).toBeVisible()
  expect(reads).not.toHaveBeenCalled()
})
it('allows write-only exact retry without order discovery even after later denial', async () => {
  permissions(false, true)
  server.use(
    http.post(detail + '/confirm', async ({ request }) => {
      const body = (await request.json()) as Body
      sends.push(body)

      return sends.length === 1
        ? fail(500)
        : sends.length === 2
          ? fail(403)
          : HttpResponse.json(response(body, 'CONFIRM', 'CONFIRMED'))
    }),
  )
  render(<AppProvider initialPath={path} />)
  await screen.findByLabelText('Order ID')
  change('Order ID', orderId)
  await click('Open order')
  await click('Confirm order')
  change('Order version', '0')
  await click('Confirm action')
  await click('Retry same action')
  await click('Retry same action')
  await done()
  expect(sends).toEqual([sends[0], sends[0], sends[0]])
  expect(reads).not.toHaveBeenCalled()
})
it('retains the cancellation reason through explicit stale review and issues a new command', async () => {
  server.use(
    http.post(detail + '/cancel', async ({ request }) => {
      const body = (await request.json()) as Body
      sends.push(body)
      if (sends.length === 1) {
        order = { ...order, status: 'CONFIRMED', version: 1 }

        return fail(409, 'ORDER_VERSION_CONFLICT')
      }

      return HttpResponse.json(response(body, 'CANCEL', 'CANCELLED', 'VOIDED'))
    }),
  )
  open()
  await click('Cancel order')
  change('Cancellation reason', '  Customer request  ')
  vi.spyOn(window, 'confirm').mockReturnValue(false)
  expect(await confirmPendingNavigation()).toBe(false)
  await click('Confirm action')
  await click('Load current order')
  await click('Review new version')
  expect(screen.getByLabelText('Cancellation reason')).toHaveValue(
    '  Customer request  ',
  )
  await click('Confirm action')
  await done()
  expect(sends[1]).toMatchObject({
    reason: 'Customer request',
    expectedVersion: 1,
  })
  expect(sends[1]?.commandId).not.toBe(sends[0]?.commandId)
})
it('keeps a missing receipt uncertain and separates a historical receipt from the later shipment', async () => {
  let receipt: OrderReceipt
  let checks = 0
  server.use(
    http.post(detail + '/confirm', async ({ request }) => {
      receipt = response((await request.json()) as Body, 'CONFIRM', 'CONFIRMED')

      return fail(500)
    }),
    http.get(detail + '/commands/:id', ({ params }) => {
      if (++checks === 1 || params.id !== receipt.commandId) return fail(404)
      order = { ...order, status: 'SHIPPED', version: 2 }

      return HttpResponse.json(receipt)
    }),
  )
  open()
  await click('Confirm order')
  await click('Confirm action')
  await click('Check receipt')
  expect(await screen.findByText(/Could not verify/)).toBeVisible()
  await click('Check receipt')
  expect(await screen.findByText(/Action recorded/)).toBeVisible()
  expect(
    within(screen.getByRole('dialog')).getByText(/Confirmed ·/),
  ).toBeVisible()
  await click('Close')
  expect(await screen.findByText(/Handed to transport/)).toBeVisible()
})
it.each(['shop', 'session'])(
  'fences a pending command after a %s switch',
  async (kind) => {
    let release!: () => void
    const gate = new Promise<void>((r) => {
      release = r
    })
    let finished!: () => void
    const done = new Promise<void>((r) => {
      finished = r
    })
    server.use(
      http.post(detail + '/confirm', async ({ request }) => {
        const body = (await request.json()) as Body
        sends.push(body)
        await gate
        finished()

        return HttpResponse.json(response(body, 'CONFIRM', 'CONFIRMED'))
      }),
    )
    open()
    await click('Confirm order')
    await click('Confirm action')
    await waitFor(() => expect(sends).toHaveLength(1))
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    expect(await confirmPendingNavigation()).toBe(true)
    if (kind === 'session') advanceSessionGeneration()
    cleanup()
    const next =
      kind === 'shop' ? path.replace(shop, crypto.randomUUID()) : path
    server.use(
      http.get('*/api/ecommerce' + next + '/' + orderId, () =>
        HttpResponse.json({ ...initial, address: 'Next workspace' }),
      ),
    )
    render(<AppProvider initialPath={next + '/' + orderId} />)
    expect(await screen.findByText('Next workspace')).toBeVisible()
    release()
    await done
    expect(screen.queryByText(/Action recorded/)).toBeNull()
    expect(screen.getByText('Next workspace')).toBeVisible()
  },
)

it('suppresses delivery during a return without exposing private case links', async () => {
  order = {
    ...initial,
    status: 'SHIPPED',
    version: 2,
    afterSales: {
      caseId: crypto.randomUUID(),
      kind: 'FAILED_DELIVERY',
      state: 'OPEN',
      version: 0,
    },
  }
  open()
  expect(await screen.findByText('Return open')).toBeVisible()
  expect(
    screen.queryByRole('button', { name: 'Record delivery and COD' }),
  ).toBeNull()
  expect(screen.queryByRole('link', { name: 'After-sales' })).toBeNull()
})
it('separates the recorded full refund from historical customer collection', async () => {
  order = {
    ...initial,
    status: 'DELIVERED',
    paymentStatus: 'COLLECTED',
    version: 3,
    afterSales: {
      caseId: crypto.randomUUID(),
      kind: 'CUSTOMER_RETURN',
      state: 'CLOSED',
      version: 2,
    },
  }
  open()
  expect(await screen.findByText('Full refund recorded')).toBeVisible()
  expect(screen.getByText('Owner confirmed customer payment')).toBeVisible()
})

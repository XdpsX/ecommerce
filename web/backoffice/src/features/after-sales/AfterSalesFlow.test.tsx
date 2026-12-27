import * as config from '@/app/config/query'
import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { workspaceOptions } from '@/features/shops/api/shops'
import { advanceSessionGeneration } from '@/shared/api/client'
import { server } from '@/test/server'
import { QueryClient } from '@tanstack/react-query'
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

const shopId = crypto.randomUUID(),
  orderId = crypto.randomUUID(),
  caseId = crypto.randomUUID(),
  skuId = crypto.randomUUID()
const path = '/shops/' + shopId + '/after-sales'
const api = '*/api/ecommerce' + path
const order = {
  orderId,
  recipientName: 'An',
  total: '246',
  currency: 'VND',
  status: 'DELIVERED',
  paymentStatus: 'COLLECTED',
  version: 3,
  eligible: true,
  lines: [
    {
      skuId,
      skuCode: 'SKU',
      productName: 'Tea',
      unitPrice: '123',
      quantity: 2,
      selections: [],
    },
  ],
}
const detail = {
  caseId,
  order,
  kind: 'CUSTOMER_RETURN',
  state: 'OPEN',
  version: 0,
  timeline: [],
}
const read = vi.fn()
const sent: Record<string, unknown>[] = []
function rights(afterSalesRead: boolean) {
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({ afterSalesRead, afterSalesWrite: true }),
    ),
  )
}
beforeEach(async () => {
  await i18n.changeLanguage('en')
  vi.stubGlobal('scrollTo', vi.fn())
  sent.length = 0
  read.mockClear()
  rights(true)
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: shopId })),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }),
    ),
    http.get(api + '/' + caseId, () => {
      read()

      return HttpResponse.json(detail)
    }),
    http.get(api, () => {
      read()

      return HttpResponse.json({ content: [], totalPages: 0, totalElements: 0 })
    }),
    http.get(
      '*/api/ecommerce/shops/' +
        shopId +
        '/orders/' +
        orderId +
        '/after-sales-context',
      () => {
        read()

        return HttpResponse.json(order)
      },
    ),
  )
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
async function sheet(name: string, list = false) {
  render(<AppProvider initialPath={path + (list ? '' : '/' + caseId)} />)
  fireEvent.click(await screen.findByRole('button', { name }))

  return within(await screen.findByRole('dialog'))
}
function change(label: RegExp, value: string) {
  fireEvent.change(within(screen.getByRole('dialog')).getByLabelText(label), {
    target: { value },
  })
}
function respond(action: string) {
  return http.post(
    api +
      (action === 'OPEN'
        ? ''
        : '/' +
          caseId +
          '/' +
          (action === 'RECORD_REFUND' ? 'refund' : action.toLowerCase())),
    async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      sent.push(body)

      return HttpResponse.json({
        shopId,
        orderId,
        caseId,
        commandId: body.caseId ?? body.commandId,
        action,
        expectedVersion: body.expectedOrderVersion ?? body.expectedVersion,
        ...body,
        state: action === 'OPEN' ? 'OPEN' : 'CLOSED',
        resultingVersion: 1,
        ...(action === 'RECORD_REFUND'
          ? { currency: 'VND', refundAmount: '246' }
          : {}),
      })
    },
  )
}
it.each([
  'Open return',
  'Cancel return',
  'Receive goods',
  'Record manual refund',
])(
  'write-only %s uses identical replay without protected GETs',
  async (name) => {
    const action = (
      {
        'Open return': 'OPEN',
        'Cancel return': 'CANCEL',
        'Receive goods': 'RECEIVE',
        'Record manual refund': 'RECORD_REFUND',
      } as Record<string, string>
    )[name]
    if (!action) throw new Error(name)
    rights(false)
    server.use(respond(action))
    const dialog = await sheet(name, true)
    change(
      action === 'OPEN' ? /Order ID/ : /Case ID/,
      action === 'OPEN' ? orderId : caseId,
    )
    change(/Version/, '1')
    if (action === 'OPEN' || action === 'RECEIVE')
      fireEvent.click(dialog.getByLabelText('Failed delivery'))
    if (action === 'RECEIVE') {
      change(/SKU ID/, skuId)
      change(/Sellable units/, '0')
    }
    if (action === 'RECORD_REFUND') change(/External reference/, 'ref')
    else change(action === 'RECEIVE' ? /Inspection note/ : /Reason/, 'returned')
    for (const box of dialog.queryAllByRole('checkbox')) fireEvent.click(box)
    const submit = dialog.getByRole('button', { name })
    expect(submit).toBeEnabled()
    server.use(
      http.post(
        api + '*',
        async ({ request }) => {
          sent.push((await request.json()) as Record<string, unknown>)

          return new HttpResponse(null, { status: 504 })
        },
        { once: true },
      ),
    )
    fireEvent.click(submit)
    fireEvent.click(
      await dialog.findByRole('button', { name: 'Retry same record' }),
    )
    expect(await dialog.findByText(/Recorded result/)).toBeVisible()
    expect(sent).toHaveLength(2)
    expect(sent[1]).toEqual(sent[0])
    expect(read).not.toHaveBeenCalled()
  },
)
it('keeps the full refund due even when no units are sellable', async () => {
  server.use(
    http.post(api + '/' + caseId + '/receive', async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      sent.push(body)

      return HttpResponse.json({
        ...body,
        caseId,
        shopId,
        orderId,
        action: 'RECEIVE',
        resultingVersion: 1,
        state: 'RECEIVED',
        refundRequired: true,
      })
    }),
  )
  const d = await sheet('Receive goods')
  expect(d.getByLabelText(/Sellable units/)).toHaveValue('')
  change(/Sellable units/, '0')
  change(/Inspection note/, 'Damaged')
  const submit = d.getByRole('button', { name: 'Receive goods' })
  expect(submit).toBeDisabled()
  fireEvent.click(d.getByRole('checkbox'))
  fireEvent.click(submit)
  fireEvent.click(submit)
  expect(await d.findByText(/Full refund due/)).toBeVisible()
  expect(sent).toHaveLength(1)
  expect(sent[0]?.lines).toEqual([{ skuId, restockQuantity: 0 }])
  await waitFor(() => expect(read).toHaveBeenCalledTimes(2))
})
it('keeps the original command uncertain on receipt 404 and subsequent access loss', async () => {
  server.use(
    http.get(api + '/' + caseId, () =>
      HttpResponse.json({ ...detail, state: 'RECEIVED', version: 1 }),
    ),
    http.get(
      api + '/' + caseId + '/commands/:id',
      () => new HttpResponse(null, { status: 404 }),
    ),
    http.post(api + '/' + caseId + '/refund', async ({ request }) => {
      sent.push((await request.json()) as Record<string, unknown>)

      return new HttpResponse(null, { status: sent.length === 1 ? 504 : 403 })
    }),
  )
  const d = await sheet('Record manual refund')
  change(/External reference/, 'REF')
  fireEvent.click(d.getByRole('checkbox'))
  fireEvent.click(d.getByRole('button', { name: 'Record manual refund' }))
  fireEvent.click(await d.findByRole('button', { name: 'Check receipt' }))
  expect(await d.findByText(/Result still unknown/)).toBeVisible()
  fireEvent.click(d.getByRole('button', { name: 'Retry same record' }))
  expect(await d.findByText(/Outcome unknown/)).toBeVisible()
  expect(sent[1]).toEqual(sent[0])
  expect(d.getByText(/Never send money/)).toBeVisible()
})
it('requires a fresh order review and command ID after stale opening', async () => {
  server.use(respond('OPEN'))
  server.use(
    http.post(
      api,
      async ({ request }) => {
        sent.push((await request.json()) as Record<string, unknown>)

        return HttpResponse.json(
          {
            code: 'AFTER_SALES_ORDER_VERSION_CONFLICT',
            status: 409,
            title: 'Conflict',
            detail: 'Conflict',
            type: 'about:blank',
          },
          { status: 409 },
        )
      },
      { once: true },
    ),
  )
  const d = await sheet('Open return', true)
  change(/Order ID/, orderId)
  fireEvent.click(d.getByRole('button', { name: 'Check order' }))
  await d.findByText(/An ·/)
  change(/Reason/, 'Damage')
  fireEvent.click(d.getByRole('button', { name: 'Open return' }))
  fireEvent.click(await d.findByRole('button', { name: 'Load current record' }))
  fireEvent.click(
    await d.findByRole('button', { name: 'Use reviewed version' }),
  )
  fireEvent.click(d.getByRole('button', { name: 'Open return' }))
  await d.findByText(/Recorded result/)
  expect(sent[1]?.caseId).not.toEqual(sent[0]?.caseId)
})
it('fences a late cancellation after session generation changes', async () => {
  let finish!: () => void
  const gate = new Promise<void>((r) => {
    finish = r
  })
  server.use(
    http.post(api + '/' + caseId + '/cancel', async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      sent.push(body)
      await gate

      return HttpResponse.json({
        ...body,
        caseId,
        shopId,
        orderId,
        action: 'CANCEL',
        state: 'CANCELLED',
      })
    }),
  )
  const d = await sheet('Cancel return')
  change(/Reason/, 'Withdrawn')
  fireEvent.click(d.getByRole('button', { name: 'Cancel return' }))
  await waitFor(() => expect(sent).toHaveLength(1))
  advanceSessionGeneration()
  finish()
  await new Promise((r) => setTimeout(r, 30))
  expect(read).toHaveBeenCalledTimes(1)
  expect(screen.queryByText(/Recorded result/)).toBeNull()
})

it('never carries a payment attestation to another known case', async () => {
  rights(false)
  const d = await sheet('Record manual refund', true)
  change(/Case ID/, caseId)
  change(/Version/, '1')
  change(/External reference/, 'ref')
  fireEvent.click(d.getByRole('checkbox'))
  expect(d.getByRole('button', { name: 'Record manual refund' })).toBeEnabled()
  change(/Case ID/, crypto.randomUUID())
  expect(d.getByRole('checkbox')).not.toBeChecked()
  expect(d.getByLabelText(/External reference/)).toHaveValue('')
  expect(d.getByRole('button', { name: 'Record manual refund' })).toBeDisabled()
})
it('requires a second no-COD check and displays zero sellable stock for failed deliveries', async () => {
  server.use(
    http.get(api + '/' + caseId, () =>
      HttpResponse.json({
        ...detail,
        kind: 'FAILED_DELIVERY',
        order: { ...order, status: 'SHIPPED', paymentStatus: 'UNCOLLECTED' },
      }),
    ),
    respond('RECEIVE'),
  )
  const d = await sheet('Receive goods')
  change(/Sellable units/, '0')
  change(/Inspection note/, 'all damaged')
  fireEvent.click(d.getByLabelText(/physically received/))
  const button = d.getByRole('button', { name: 'Receive goods' })
  expect(button).toBeDisabled()
  fireEvent.click(d.getByLabelText(/no COD was collected/))
  fireEvent.click(button)
  await d.findByText(/Recorded result/)
  expect(sent[0]).toMatchObject({
    noCodCollectedConfirmed: true,
    allUnitsReceived: true,
    lines: [{ skuId, restockQuantity: 0 }],
  })
})
it('keeps a late receipt from another shop out of the current page', async () => {
  const other = crypto.randomUUID()
  let release!: () => void
  const gate = new Promise<void>((r) => {
    release = r
  })
  let started = false
  server.use(
    http.post(api + '/' + caseId + '/cancel', async ({ request }) => {
      sent.push((await request.json()) as Record<string, unknown>)

      return HttpResponse.error()
    }),
    http.get(api + '/' + caseId + '/commands/:commandId', async () => {
      started = true
      await gate

      return HttpResponse.json({
        ...sent[0],
        caseId,
        shopId,
        orderId,
        action: 'CANCEL',
        state: 'CANCELLED',
      })
    }),
    http.get(api.replace(shopId, other) + '/' + caseId, () =>
      HttpResponse.json({
        ...detail,
        order: { ...order, recipientName: 'Other Shop' },
      }),
    ),
  )
  const d = await sheet('Cancel return')
  change(/Reason/, 'withdraw')
  fireEvent.click(d.getByRole('button', { name: 'Cancel return' }))
  fireEvent.click(await d.findByRole('button', { name: 'Check receipt' }))
  await waitFor(() => expect(started).toBe(true))
  cleanup()
  render(
    <AppProvider initialPath={path.replace(shopId, other) + '/' + caseId} />,
  )
  release()
  await screen.findByText(/Other Shop/)
  await waitFor(() => expect(screen.getByText(/Other Shop/)).toBeVisible())
  expect(screen.queryByText(/Recorded result/)).toBeNull()
  expect(read).toHaveBeenCalledTimes(1)
})
it('keeps the exact receipt check when renewed claims remove write access', async () => {
  const client = config.createQueryClient()
  vi.spyOn(config, 'createQueryClient').mockReturnValue(client)
  server.use(
    http.post(api + '/' + caseId + '/cancel', async ({ request }) => {
      sent.push((await request.json()) as Record<string, unknown>)

      return HttpResponse.error()
    }),
    http.get(api + '/' + caseId + '/commands/:commandId', () =>
      HttpResponse.json({
        ...sent[0],
        caseId,
        shopId,
        orderId,
        action: 'CANCEL',
        state: 'CANCELLED',
      }),
    ),
  )
  const d = await sheet('Cancel return')
  change(/Reason/, 'withdraw')
  fireEvent.click(d.getByRole('button', { name: 'Cancel return' }))
  await d.findByRole('button', { name: 'Retry same record' })
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({ afterSalesRead: true, afterSalesWrite: false }),
    ),
  )
  const key = workspaceOptions(shopId).queryKey
  expect(client.getQueryData(key)?.afterSalesWrite).toBe(true)
  await client.invalidateQueries({ queryKey: key })
  expect(client.getQueryData(key)?.afterSalesWrite).toBe(false)
  await waitFor(() =>
    expect(d.queryByRole('button', { name: 'Retry same record' })).toBeNull(),
  )
  fireEvent.click(d.getByRole('button', { name: 'Check receipt' }))
  expect(await d.findByText(/Recorded result/)).toBeVisible()
  expect(sent).toHaveLength(1)
})
it.each([true, false])(
  'refreshes order and stock after receipt only with their independent rights (%s)',
  async (allowed) => {
    const invalidate = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    server.use(
      http.get('*/api/ecommerce/workspaces', () =>
        HttpResponse.json({
          afterSalesRead: true,
          afterSalesWrite: true,
          inventoryRead: allowed,
          orderRead: allowed,
        }),
      ),
      respond('RECEIVE'),
    )
    const d = await sheet('Receive goods')
    change(/Sellable units/, '2')
    change(/Inspection note/, 'sealed')
    fireEvent.click(d.getByRole('checkbox'))
    fireEvent.click(d.getByRole('button', { name: 'Receive goods' }))
    await d.findByText(/Recorded result/)
    const roots = invalidate.mock.calls.map(
      ([filters]) => filters?.queryKey?.[0],
    )
    expect(roots.includes('inventory')).toBe(allowed)
    expect(roots.includes('orders')).toBe(allowed)
  },
)

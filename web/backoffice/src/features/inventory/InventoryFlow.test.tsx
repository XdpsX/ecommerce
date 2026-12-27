import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import type { InventoryAdjustmentRequest as Command } from '@/shared/api/generated/model'
import { confirmPendingNavigation } from '@/shared/lib/navigationGuard'
import { server } from '@/test/server'
import { onlineManager } from '@tanstack/react-query'
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const shop = '22222222-2222-4222-8222-222222222222'
const skuId = '33333333-3333-4333-8333-333333333333'
const path = '/shops/' + shop + '/inventory'
const api = '*/api/ecommerce' + path
const item = {
  skuId,
  skuCode: 'BLUE-10',
  productName: 'Tea',
  skuStatus: 'INACTIVE',
  productId: crypto.randomUUID(),
  onHand: 0,
  reserved: 0,
  available: 0,
  version: 0,
  updatedAt: null,
  updatedBy: null,
}
const empty = {
  content: [],
  number: 0,
  size: 20,
  totalPages: 0,
  totalElements: 0,
}
const sends: Command[] = []
const reads = vi.fn()
function receipt(command: Command) {
  return {
    id: command.adjustmentId,
    skuId,
    reason: command.reason,
    note: command.note,
    delta: command.delta,
    versionAfter: command.expectedVersion + 1,
    quantityBefore: 0,
    quantityAfter: command.delta,
    createdBy: shop,
    createdAt: '2026-12-26T00:00:00Z',
  }
}
function fail(status: number, code = 'UNKNOWN_ERROR') {
  return HttpResponse.json(
    { status, code, type: 'about:blank', title: code, detail: code },
    { status },
  )
}
function install(read = true, write = true) {
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: shop })),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }),
    ),
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({
        inventoryRead: read,
        inventoryWrite: write,
        shopRead: false,
        productRead: false,
      }),
    ),
    http.get(api + '/' + skuId, () => {
      reads()

      return HttpResponse.json(item)
    }),
    http.get(api + '/' + skuId + '/activity', () => {
      reads()

      return HttpResponse.json(empty)
    }),
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      const body = (await request.json()) as Command
      sends.push(body)

      return HttpResponse.json(receipt(body))
    }),
  )
}
beforeEach(async () => {
  await i18n.changeLanguage('en')
  vi.stubGlobal('scrollTo', vi.fn())
  sends.length = 0
  reads.mockClear()
  install()
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
async function open() {
  render(<AppProvider initialPath={path + '/' + skuId} />)
  fireEvent.click(await screen.findByRole('button', { name: 'Adjust stock' }))

  return within(await screen.findByRole('dialog'))
}
function enter(label: string | RegExp, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}
function submit() {
  fireEvent.click(screen.getByRole('button', { name: 'Confirm adjustment' }))
}
it('filters a bookmarked list and distinguishes unverified and recorded zeros without Product access', async () => {
  install(true, false)
  let url = ''
  server.use(
    http.get(api, ({ request }) => {
      url = request.url

      return HttpResponse.json({
        ...empty,
        totalElements: 2,
        totalPages: 1,
        content: [
          item,
          {
            ...item,
            skuId: crypto.randomUUID(),
            skuCode: 'BLUE-11',
            version: 2,
            updatedBy: shop,
            updatedAt: '2026-12-26T00:00:00Z',
          },
        ],
      })
    }),
  )
  render(<AppProvider initialPath={path + '?stockState=OUT_OF_STOCK&q=BLUE'} />)
  expect(await screen.findByText('BLUE-11')).toBeVisible()
  expect(screen.getAllByText('Opening stock not verified')).toHaveLength(1)
  expect(screen.queryByRole('link', { name: 'Tea' })).not.toBeInTheDocument()
  expect(url).toContain('stockState=OUT_OF_STOCK')
  expect(url).toContain('q=BLUE')
})
it('requires a counted-zero confirmation and preserves the original command on double click', async () => {
  const dialog = await open()
  const button = dialog.getByRole('button', { name: 'Confirm adjustment' })
  for (const value of ['-1', '0.5', '2147483648', '0']) {
    enter('Units', value)
    expect(button).toBeDisabled()
  }
  fireEvent.click(dialog.getByRole('checkbox'))
  enter(/Note/, 'e\u0301'.repeat(501))
  expect(button).toBeDisabled()
  enter(/Note/, ' e\u0301 ')
  fireEvent.click(button)
  fireEvent.click(button)
  expect(await screen.findByText(/Adjustment recorded/)).toBeVisible()
  expect(sends[0]?.adjustmentId).toMatch(/^[a-f0-9-]{36}$/)
  expect(sends).toEqual([
    {
      adjustmentId: sends[0]?.adjustmentId,
      expectedVersion: 0,
      reason: 'CORRECTION',
      delta: 0,
      note: 'é',
    },
  ])
})
it('does not discover balances for write-only users, keeps the frozen command through retry denial', async () => {
  install(false, true)
  server.use(
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      const body = (await request.json()) as Command
      sends.push(body)

      return sends.length === 1
        ? fail(502)
        : sends.length === 2
          ? fail(403)
          : HttpResponse.json(receipt(body))
    }),
  )
  const dialog = await open()
  enter('Inventory version', '4')
  enter('Units', '2')
  submit()
  for (let i = 0; i < 2; i++) {
    const retry = await dialog.findByRole('button', {
      name: 'Retry same adjustment',
    })
    expect(dialog.queryByText('Check adjustment')).toBeNull()
    fireEvent.click(retry)
  }
  expect(await screen.findByText(/Adjustment recorded/)).toBeVisible()
  expect(sends).toEqual([sends[0], sends[0], sends[0]])
  expect(reads).not.toHaveBeenCalled()
})
it('keeps an in-flight 404 uncertain and resolves by receipt without replacing the current balance', async () => {
  let checks = 0
  server.use(
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      sends.push((await request.json()) as Command)

      return fail(504)
    }),
    http.get(api + '/adjustments/:id', ({ params }) => {
      checks++
      if (params.id !== sends[0]?.adjustmentId || checks === 1) return fail(404)

      return HttpResponse.json(receipt(sends[0]!))
    }),
  )
  await open()
  enter('Units', '3')
  submit()
  fireEvent.click(await screen.findByText('Check adjustment'))
  expect(await screen.findByText(/Could not verify/)).toBeVisible()
  vi.spyOn(window, 'confirm').mockReturnValue(false)
  expect(await confirmPendingNavigation()).toBe(false)
  server.use(
    http.get(api + '/' + skuId, () =>
      HttpResponse.json({ ...item, onHand: 17, version: 5 }),
    ),
  )
  fireEvent.click(screen.getByText('Check adjustment'))
  expect(await screen.findByText(/Adjustment recorded/)).toBeVisible()
  expect(await screen.findByText('17')).toBeInTheDocument()
  expect(sends).toHaveLength(1)
})
it('requires review of the latest version before issuing a new command', async () => {
  await open()
  server.use(
    http.get(api + '/' + skuId, () =>
      HttpResponse.json({ ...item, onHand: 8, version: 3 }),
    ),
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      const body = (await request.json()) as Command
      sends.push(body)

      return sends.length === 1
        ? fail(409, 'INVENTORY_VERSION_CONFLICT')
        : HttpResponse.json(receipt(body))
    }),
  )
  enter('Units', '5')
  act(() => {
    onlineManager.setOnline(false)
    onlineManager.setOnline(true)
  })
  expect(await screen.findByText('Inventory version 3')).toBeInTheDocument()
  expect(screen.getByLabelText('Units')).toHaveValue('5')
  submit()
  fireEvent.click(await screen.findByText('Load current stock'))
  expect(await screen.findByText(/Current stock 8/)).toBeVisible()
  fireEvent.click(screen.getByText('Review new version'))
  expect(screen.getByLabelText('Units')).toHaveValue('5')
  submit()
  await waitFor(() => expect(sends).toHaveLength(2))
  expect(sends.map((c) => c.expectedVersion)).toEqual([0, 3])
  expect(sends[0]?.adjustmentId).not.toEqual(sends[1]?.adjustmentId)
})

it('keeps read-only history available without adjustment or product permissions', async () => {
  install(true, false)
  render(<AppProvider initialPath={path + '/' + skuId} />)
  expect(await screen.findByText('No stock changes recorded.')).toBeVisible()
  expect(screen.queryByRole('button', { name: 'Adjust stock' })).toBeNull()
  expect(screen.queryByRole('link', { name: 'Tea' })).toBeNull()
})
it('does not submit an invalid decrease and explains contention separately from a lost response', async () => {
  server.use(
    http.get(api + '/' + skuId, () =>
      HttpResponse.json({ ...item, onHand: 4, version: 1 }),
    ),
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      sends.push((await request.json()) as Command)

      return fail(503, 'WRITE_CONTENTION')
    }),
  )
  await open()
  fireEvent.click(screen.getByLabelText('Decrease'))
  enter('Units', '5')
  expect(screen.getByText(/not enough units/)).toBeVisible()
  expect(screen.getByText('Confirm adjustment')).toBeDisabled()
  enter('Units', '2')
  submit()
  expect(await screen.findByText(/Stock is busy/)).toBeVisible()
  expect(sends[0]?.delta).toBe(-2)
  fireEvent.click(screen.getByText('Edit draft'))
  expect(screen.getByLabelText('Units')).toHaveValue('2')
})
it('detaches a pending adjustment when leaving for another owned Shop', async () => {
  const other = crypto.randomUUID()
  const next = path.replace(shop, other)
  let release!: () => void
  let complete!: () => void
  const gate = new Promise<void>((resolve) => {
    release = resolve
  })
  const finished = new Promise<void>((resolve) => {
    complete = resolve
  })
  server.use(
    http.post(api + '/' + skuId + '/adjustments', async ({ request }) => {
      const command = (await request.json()) as Command
      sends.push(command)
      await gate
      complete()

      return HttpResponse.json(receipt(command))
    }),
    http.get('*/api/ecommerce' + next + '/' + skuId, () =>
      HttpResponse.json({ ...item, skuCode: 'OTHER' }),
    ),
    http.get('*/api/ecommerce' + next + '/' + skuId + '/activity', () =>
      HttpResponse.json(empty),
    ),
  )
  await open()
  enter('Units', '4')
  submit()
  await waitFor(() => expect(sends).toHaveLength(1))
  expect(await screen.findByText(/Recording adjustment/)).toBeVisible()
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  expect(await confirmPendingNavigation()).toBe(true)
  cleanup()
  render(<AppProvider initialPath={next + '/' + skuId} />)
  expect(await screen.findByRole('heading', { name: 'OTHER' })).toBeVisible()
  release()
  await finished
  expect(screen.queryByText(/Adjustment recorded/)).toBeNull()
  expect(screen.getByRole('heading', { name: 'OTHER' })).toBeVisible()
})

it('distinguishes reserved stock from physical changes and blocks reductions below the reserved floor', async () => {
  server.use(
    http.get(api + '/' + skuId, () =>
      HttpResponse.json({
        ...item,
        onHand: 5,
        reserved: 4,
        available: 1,
        version: 2,
      }),
    ),
    http.get(api + '/' + skuId + '/activity', () =>
      HttpResponse.json({
        ...empty,
        totalPages: 1,
        totalElements: 2,
        content: [
          {
            source: 'ORDER',
            orderId: shop,
            operation: 'RESERVE',
            quantityBefore: 5,
            quantityAfter: 5,
            reservedBefore: 0,
            reservedAfter: 4,
            versionAfter: 2,
            createdAt: '2026-12-26T00:00:00Z',
            createdBy: shop,
          },
          {
            source: 'MANUAL',
            operation: 'RESTOCK',
            quantityBefore: 0,
            quantityAfter: 5,
            versionAfter: 1,
            createdAt: '2026-12-25T00:00:00Z',
            createdBy: shop,
          },
        ],
      }),
    ),
  )
  render(<AppProvider initialPath={path + '/' + skuId} />)
  expect(await screen.findByText('0 → 4')).toBeVisible()
  expect(screen.getByText('Not recorded')).toBeVisible()
  fireEvent.click(screen.getByText('Adjust stock'))
  fireEvent.click(screen.getByLabelText('Decrease'))
  enter('Units', '2')
  expect(screen.getByText(/cannot fall below/)).toBeVisible()
  expect(screen.getByText('Confirm adjustment')).toBeDisabled()
})

it.each([true, false])(
  'gates the return case link on after-sales read (%s)',
  async (afterSalesRead) => {
    const caseId = crypto.randomUUID()
    server.use(
      http.get('*/api/ecommerce/workspaces', () =>
        HttpResponse.json({ inventoryRead: true, afterSalesRead }),
      ),
      http.get(api + '/' + skuId + '/activity', () =>
        HttpResponse.json({
          ...empty,
          totalPages: 1,
          totalElements: 1,
          content: [
            {
              source: 'RETURN',
              caseId,
              orderId: shop,
              operation: 'RETURN',
              quantityBefore: 1,
              quantityAfter: 3,
              reservedBefore: 0,
              reservedAfter: 0,
              versionAfter: 4,
              createdAt: '2026-12-27T00:00:00Z',
              createdBy: shop,
            },
          ],
        }),
      ),
    )
    render(<AppProvider initialPath={path + '/' + skuId} />)
    await screen.findAllByText(/Customer stock return/)
    expect(!!screen.queryByRole('link', { name: caseId })).toBe(afterSalesRead)
  },
)

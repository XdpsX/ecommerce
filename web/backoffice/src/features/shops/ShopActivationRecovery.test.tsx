import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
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

const ownerId = '11111111-1111-4111-8111-111111111111'
const shopAId = '22222222-2222-4222-8222-222222222222'
const shopBId = '33333333-3333-4333-8333-333333333333'

function shop(id: string, name: string) {
  return {
    id,
    ownerId,
    name,
    slug: name.toLowerCase(),
    description: null,
    currency: 'VND',
    status: 'PENDING',
    visibility: 'PRIVATE',
    version: 1,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: ownerId,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: ownerId,
  }
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
  server.use(
    http.get('*/bff/session', () => HttpResponse.json({ subject: ownerId })),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/admin/shops', () =>
      HttpResponse.json({
        content: [shop(shopAId, 'Shop A'), shop(shopBId, 'Shop B')],
        totalElements: 2,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    ),
  )
  Object.defineProperty(window, 'confirm', {
    configurable: true,
    value: vi.fn(() => true),
  })
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('keeps each uncertain activation fenced when another Shop is acted on', async () => {
  const user = userEvent.setup()
  const activationRequests: string[] = []
  let shopBRequests = 0
  server.use(
    http.post('*/api/ecommerce/admin/shops/:id/activate', ({ params }) => {
      const id = String(params.id)
      activationRequests.push(id)
      if (id === shopAId) return HttpResponse.error()
      shopBRequests++
      if (shopBRequests === 1) return HttpResponse.json(shop(shopBId, 'Shop B'))

      return HttpResponse.json(
        {
          type: 'about:blank',
          title: 'Failure',
          status: 502,
          code: 'UPSTREAM_FAILURE',
        },
        { status: 502 },
      )
    }),
  )

  render(<AppProvider initialPath="/platform/shops" />)
  await user.click(await screen.findByRole('link', { name: 'Shops' }))

  const rowA = (await screen.findByText('Shop A')).closest('tr')!
  const rowB = screen.getByText('Shop B').closest('tr')!
  await user.click(within(rowA).getByRole('button', { name: 'Activate' }))
  expect(
    await within(rowA).findByRole('button', { name: 'Check current state' }),
  ).toBeVisible()

  await user.click(within(rowB).getByRole('button', { name: 'Activate' }))
  await waitFor(() => expect(activationRequests).toHaveLength(2))
  expect(
    within(rowA).getByRole('button', { name: 'Check current state' }),
  ).toBeVisible()
  expect(within(rowA).getByRole('button', { name: 'Activate' })).toBeDisabled()

  await user.click(within(rowB).getByRole('button', { name: 'Activate' }))
  await waitFor(() => expect(activationRequests).toHaveLength(3))
  expect(
    within(rowA).getByRole('button', { name: 'Check current state' }),
  ).toBeVisible()
  expect(
    within(rowB).getByRole('button', { name: 'Check current state' }),
  ).toBeVisible()
})

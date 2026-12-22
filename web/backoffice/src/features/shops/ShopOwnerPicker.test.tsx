import i18n from '@/app/i18n'
import { AppProvider } from '@/app/providers/AppProvider'
import { server } from '@/test/server'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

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
    http.get('*/bff/session', () =>
      HttpResponse.json({ subject: '11111111-1111-4111-8111-111111111111' }),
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
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

it('paginates Owner candidates without loading the whole directory', async () => {
  const user = userEvent.setup()
  const requestedPages: string[] = []
  const ownerDetailRequests: string[] = []
  server.use(
    http.get('*/api/identity/admin/administrators', ({ request }) => {
      const url = new URL(request.url)
      const page = url.searchParams.get('page') ?? '0'
      requestedPages.push(page)
      const index = Number(page)
      const account = {
        id: `${index + 1}1111111-1111-4111-8111-111111111111`,
        username: `owner-${index + 1}`,
        displayName: `Owner ${index + 1}`,
        enabled: true,
        roleCodes: [],
      }

      return HttpResponse.json({
        items: [account],
        page: index,
        size: 20,
        total: 21,
      })
    }),
    http.get('*/api/identity/admin/administrators/:id', ({ params }) => {
      const id = String(params.id)
      ownerDetailRequests.push(id)

      return HttpResponse.json({
        id,
        username: `owner-${id.startsWith('2') ? '2' : '1'}`,
        displayName: `Owner ${id.startsWith('2') ? '2' : '1'}`,
        enabled: true,
        roleCodes: ['SHOP_OWNER'],
      })
    }),
  )

  render(<AppProvider initialPath="/platform/shops" />)
  await user.click(await screen.findByRole('link', { name: 'Shops' }))
  await screen.findByRole('heading', { name: 'Shops' })
  await user.click(await screen.findByRole('button', { name: 'Create shop' }))

  expect(await screen.findByText('Page 1 of 2 · 21 accounts')).toBeVisible()
  expect(requestedPages).toEqual(['0'])

  await user.click(screen.getByRole('button', { name: 'Next' }))
  await waitFor(() => expect(requestedPages).toEqual(['0', '1']))
  expect(await screen.findByText('Page 2 of 2 · 21 accounts')).toBeVisible()

  const dialog = screen.getByRole('dialog', { name: 'Create shop' })
  await user.click(screen.getByRole('combobox', { name: /Owner account/ }))
  const ownerOptions = await screen.findByRole('listbox')
  expect(dialog).toContainElement(ownerOptions)
  await user.click(await screen.findByRole('option', { name: /Owner 2/ }))
  expect(
    await screen.findByText('Enabled account with SHOP_OWNER role.'),
  ).toBeVisible()
  expect(ownerDetailRequests).toEqual(['21111111-1111-4111-8111-111111111111'])
})

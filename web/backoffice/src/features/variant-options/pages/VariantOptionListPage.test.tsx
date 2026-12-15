import { VariantOptionListPage } from './VariantOptionListPage'
import i18n from '@/app/i18n'
import type { SessionContextValue } from '@/features/auth/session'
import { SessionContext } from '@/features/auth/session'
import type { VariantOption } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { within } from '@testing-library/react'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

let navigateMock: ReturnType<typeof vi.fn>

vi.mock('@tanstack/react-router', () => ({
  useNavigate: () => navigateMock,
  useSearch: () => ({
    page: 0,
    size: 20,
    sortBy: 'name',
    sortDirection: 'asc',
  }),
  useBlocker: () => undefined,
  Link: (props: { children: ReactNode; to: string }) => (
    <a href={props.to}>{props.children}</a>
  ),
}))

const session: SessionContextValue = {
  status: 'authenticated',
  hasSessionSnapshot: true,
  sessionExpired: false,
  subject: 'actor',
  displayName: 'Admin User',
  username: undefined,
  logoutPending: false,
  logoutFailed: false,
  logout: () => Promise.resolve(),
  retry: () => undefined,
}

function renderPage() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })

  return render(
    <SessionContext.Provider value={session}>
      <QueryClientProvider client={client}>
        <VariantOptionListPage />
      </QueryClientProvider>
    </SessionContext.Provider>,
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  navigateMock = vi.fn()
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
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('VariantOptionListPage', () => {
  it('creates an inactive option without sending a blank code, then opens its detail', async () => {
    const user = userEvent.setup()
    let body: Record<string, unknown> | undefined
    const created: VariantOption = {
      id: '22222222-2222-4222-8222-222222222222',
      code: 'size',
      name: 'Size',
      status: 'INACTIVE',
      version: 0,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: 'actor',
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: 'actor',
      values: [],
    }
    server.use(
      http.get('*/api/ecommerce/admin/variant-options', () =>
        HttpResponse.json({
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
          size: 20,
        }),
      ),
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.post(
        '*/api/ecommerce/admin/variant-options',
        async ({ request }) => {
          body = (await request.json()) as Record<string, unknown>

          return HttpResponse.json(created)
        },
      ),
    )

    renderPage()
    await user.click(
      await screen.findByRole('button', { name: 'Create option' }),
    )
    const dialog = await screen.findByRole('dialog')
    await user.type(
      within(dialog).getByRole('textbox', { name: 'Name' }),
      'Size',
    )
    await user.click(
      within(dialog).getByRole('button', { name: 'Create option' }),
    )

    await waitFor(() =>
      expect(body).toMatchObject({ name: 'Size', status: 'INACTIVE' }),
    )
    expect(body).not.toHaveProperty('code')
    expect(navigateMock).toHaveBeenCalledWith(
      expect.objectContaining({
        to: '/variant-options/$optionId',
        params: { optionId: created.id },
      }),
    )
  })
})

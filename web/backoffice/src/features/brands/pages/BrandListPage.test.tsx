import { BrandListPage } from './BrandListPage'
import i18n from '@/app/i18n'
import {
  SessionContext,
  type SessionContextValue,
} from '@/features/auth/session'
import type { Brand } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

let navigateMock: ReturnType<typeof vi.fn>

vi.mock('@tanstack/react-router', () => ({
  useNavigate: () => navigateMock,
  useSearch: () => ({
    page: 0,
    size: 20,
    sortBy: 'updatedAt',
    sortDirection: 'desc',
  }),
}))

const session: SessionContextValue = {
  status: 'authenticated',
  hasSessionSnapshot: true,
  sessionExpired: false,
  subject: 'current-actor',
  displayName: 'Admin User',
  username: undefined,
  logoutPending: false,
  logoutFailed: false,
  logout: () => Promise.resolve(),
  retry: () => undefined,
}

const brand: Brand = {
  id: '22222222-2222-4222-8222-222222222222',
  name: 'Acme',
  slug: 'acme',
  description: null,
  logoAssetId: null,
  logo: null,
  status: 'ACTIVE',
  visibility: 'PUBLIC',
  effectivelyVisible: true,
  version: 1,
  createdAt: '2026-01-01T00:00:00Z',
  createdBy: 'current-actor',
  updatedAt: '2026-03-04T05:06:00Z',
  updatedBy: 'another-actor-id',
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })

  return render(
    <SessionContext.Provider value={session}>
      <QueryClientProvider client={queryClient}>
        <BrandListPage />
      </QueryClientProvider>
    </SessionContext.Provider>,
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  navigateMock = vi.fn()
  server.use(
    http.get('*/api/ecommerce/admin/brands', () =>
      HttpResponse.json({
        content: [brand],
        totalElements: 1,
        totalPages: 1,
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

describe('BrandListPage', () => {
  it('provides record-specific actions and shows the available updater identifier and date', async () => {
    renderPage()

    expect(
      await screen.findByRole('button', { name: 'Edit Acme' }),
    ).toBeVisible()
    expect(screen.getByRole('button', { name: 'Delete Acme' })).toBeVisible()
    expect(screen.getByText('another-actor-id')).toBeVisible()
    expect(
      document.querySelector('time[datetime="2026-03-04T05:06:00Z"]'),
    ).toBeInTheDocument()
  })
})

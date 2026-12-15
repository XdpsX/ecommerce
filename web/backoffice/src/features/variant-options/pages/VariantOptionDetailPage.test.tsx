import { VariantOptionDetailPage } from './VariantOptionDetailPage'
import i18n from '@/app/i18n'
import type { SessionContextValue } from '@/features/auth/session'
import { SessionContext } from '@/features/auth/session'
import type { VariantOption } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const optionId = '22222222-2222-4222-8222-222222222222'
let navigationMock: ReturnType<typeof vi.fn>

vi.mock('@tanstack/react-router', () => ({
  useParams: () => ({ optionId }),
  useSearch: () => ({
    page: 0,
    size: 20,
    sortBy: 'name',
    sortDirection: 'asc',
  }),
  useNavigate: () => navigationMock,
  useBlocker: () => undefined,
  Link: (props: { children: ReactNode; to: string; search?: unknown }) => (
    <a href={props.to}>{props.children}</a>
  ),
}))

const option: VariantOption = {
  id: optionId,
  code: 'size',
  name: 'Size',
  status: 'ACTIVE',
  version: 0,
  createdAt: '2026-01-01T00:00:00Z',
  createdBy: 'actor',
  updatedAt: '2026-01-01T00:00:00Z',
  updatedBy: 'other-actor',
  values: [
    {
      id: '33333333-3333-4333-8333-333333333333',
      code: 'small',
      name: 'Small',
      status: 'INACTIVE',
      position: 0,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: 'actor',
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: 'actor',
    },
  ],
}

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
        <VariantOptionDetailPage />
      </QueryClientProvider>
    </SessionContext.Provider>,
  )
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  navigationMock = vi.fn()
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('VariantOptionDetailPage', () => {
  it('shows the complete aggregate including inactive values without fetching per-value details', async () => {
    let detailRequests = 0
    let valueDetailRequests = 0
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () => {
        detailRequests++

        return HttpResponse.json(option)
      }),
      http.get(
        '*/api/ecommerce/admin/variant-options/:id/values/:valueId',
        () => {
          valueDetailRequests++

          return HttpResponse.json({})
        },
      ),
    )

    renderPage()

    expect(await screen.findByRole('heading', { name: 'Size' })).toBeTruthy()
    expect(screen.getByText('Small')).toBeTruthy()
    expect(screen.getByText('Inactive')).toBeTruthy()
    expect(screen.getAllByText('1', { exact: true }).length).toBeGreaterThan(0)
    expect(detailRequests).toBe(1)
    expect(valueDetailRequests).toBe(0)
  })

  it('saves a new inactive value with the option root version', async () => {
    const user = userEvent.setup()
    let body: Record<string, unknown> | undefined
    let current = option
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json(current),
      ),
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.post(
        '*/api/ecommerce/admin/variant-options/:id/values',
        async ({ request }) => {
          body = (await request.json()) as Record<string, unknown>
          current = {
            ...option,
            version: 1,
            values: [
              ...option.values,
              {
                ...option.values[0]!,
                id: '44444444-4444-4444-8444-444444444444',
                name: 'Medium',
                code: 'medium',
                status: 'INACTIVE',
                position: 1,
              },
            ],
          }

          return HttpResponse.json(current)
        },
      ),
    )

    renderPage()
    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Add value' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Medium')
    expect(screen.getAllByText('Inactive').length).toBeGreaterThan(0)
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() =>
      expect(body).toMatchObject({
        name: 'Medium',
        status: 'INACTIVE',
        expectedVersion: 0,
      }),
    )
    expect(await screen.findByText('Medium')).toBeTruthy()
  })

  it('requires a reviewed latest version before retrying metadata after a conflict', async () => {
    const user = userEvent.setup()
    const latest: VariantOption = {
      ...option,
      name: 'Updated size',
      status: 'INACTIVE',
      version: 1,
    }
    let reads = 0
    const updateBodies: Record<string, unknown>[] = []
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () => {
        reads++

        return HttpResponse.json(reads === 1 ? option : latest)
      }),
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.put(
        '*/api/ecommerce/admin/variant-options/:id',
        async ({ request }) => {
          updateBodies.push((await request.json()) as Record<string, unknown>)
          if (updateBodies.length === 1) {
            return HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Version conflict',
                code: 'VARIANT_OPTION_VERSION_CONFLICT',
              },
              { status: 409 },
            )
          }

          return HttpResponse.json({
            ...latest,
            name: 'Garment size',
            status: 'ACTIVE',
            version: 2,
          })
        },
      ),
    )

    renderPage()
    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getAllByRole('button', { name: 'Edit' })[0]!)
    const nameInput = screen.getByRole('textbox', { name: 'Name' })
    await user.clear(nameInput)
    await user.type(nameInput, 'Garment size')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('heading', {
        name: 'This option changed while you were editing',
      }),
    ).toBeTruthy()
    expect(screen.getAllByText('Updated size').length).toBeGreaterThan(0)
    expect(
      screen.getByText(/latest status differs from the original/i),
    ).toBeTruthy()
    await user.click(
      screen.getByRole('button', { name: 'Save reviewed change' }),
    )

    await waitFor(() => expect(updateBodies).toHaveLength(2))
    expect(updateBodies[0]).toMatchObject({
      name: 'Garment size',
      status: 'ACTIVE',
      expectedVersion: 0,
    })
    expect(updateBodies[1]).toMatchObject({
      name: 'Garment size',
      status: 'ACTIVE',
      expectedVersion: 1,
    })
  })

  it('shows a value status overwrite before the reviewed full-value retry', async () => {
    const user = userEvent.setup()
    const base: VariantOption = {
      ...option,
      values: [{ ...option.values[0]!, name: 'Small', status: 'ACTIVE' }],
    }
    const latest: VariantOption = {
      ...base,
      version: 1,
      values: [{ ...base.values[0]!, status: 'INACTIVE' }],
    }
    let reads = 0
    const childWrites: Record<string, unknown>[] = []
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json(reads++ === 0 ? base : latest),
      ),
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.put(
        '*/api/ecommerce/admin/variant-options/:id/values/:valueId',
        async ({ request }) => {
          childWrites.push((await request.json()) as Record<string, unknown>)

          return HttpResponse.json(
            {
              type: 'about:blank',
              title: 'Conflict',
              status: 409,
              detail: 'The Variant Option has changed.',
              code: 'VARIANT_OPTION_VERSION_CONFLICT',
            },
            { status: 409 },
          )
        },
      ),
    )

    renderPage()
    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getAllByRole('button', { name: 'Edit' })[1]!)
    const nameInput = screen.getByRole('textbox', { name: 'Name' })
    await user.clear(nameInput)
    await user.type(nameInput, 'Tiny')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(childWrites).toHaveLength(1))

    expect(
      await screen.findByText(/latest value status differs from the original/i),
    ).toBeTruthy()
    expect(screen.getAllByText('Tiny').length).toBeGreaterThan(0)
    expect(
      screen.getByRole('region', {
        name: 'This option changed while you were editing',
      }),
    ).toBeTruthy()
    await user.click(
      screen.getByRole('button', { name: 'Save reviewed change' }),
    )
    await waitFor(() => expect(childWrites).toHaveLength(2))
    expect(childWrites[1]).toMatchObject({
      name: 'Tiny',
      status: 'ACTIVE',
      expectedVersion: 1,
    })
  })

  it('saves keyboard-reordered complete membership including inactive values', async () => {
    const user = userEvent.setup()
    const small = option.values[0]!
    const large = {
      ...small,
      id: '55555555-5555-4555-8555-555555555555',
      name: 'Large',
      code: 'large',
      status: 'ACTIVE' as const,
      position: 1,
    }
    let current: VariantOption = { ...option, values: [small, large] }
    let orderBody: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json(current),
      ),
      http.get('*/bff/csrf', () =>
        HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
      ),
      http.put(
        '*/api/ecommerce/admin/variant-options/:id/values/order',
        async ({ request }) => {
          orderBody = (await request.json()) as Record<string, unknown>
          const ids = orderBody.orderedIds as string[]
          current = {
            ...current,
            version: 1,
            values: ids.map((id, position) => {
              const value = current.values.find((item) => item.id === id)
              if (!value) throw new Error('Unknown value in order')

              return { ...value, position }
            }),
          }

          return HttpResponse.json(current)
        },
      ),
    )

    renderPage()
    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Reorder' }))
    await user.click(screen.getByRole('button', { name: 'Move Small down' }))
    await user.click(screen.getByRole('button', { name: 'Save order' }))

    await waitFor(() =>
      expect(orderBody).toMatchObject({
        orderedIds: [large.id, small.id],
        expectedVersion: 0,
      }),
    )
  })
})

import '@/app/i18n'
import { RequireAuth } from './RequireAuth'
import { useSession } from '@/features/auth/session'
import { SessionProvider } from '@/features/auth/SessionProvider'
import { CategoryFormDialog } from '@/features/categories/components/CategoryFormDialog'
import type { GetSession200 } from '@/shared/api/generated/model'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
} from '@tanstack/react-router'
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

const subjectA = '11111111-1111-4111-8111-111111111111'
const subjectB = '22222222-2222-4222-8222-222222222222'

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

beforeEach(() => {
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

function SessionProbe() {
  const session = useSession()

  return (
    <>
      <output data-testid="session-status">{session.status}</output>
      <button type="button" onClick={session.retry}>
        Check session
      </button>
      <RequireAuth>
        <CategoryFormDialog
          nodes={[]}
          onClose={() => undefined}
          onSaved={() => undefined}
        />
      </RequireAuth>
    </>
  )
}

function renderProtectedEditor() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const root = createRootRoute({ component: Outlet })
  const protectedRoute = createRoute({
    getParentRoute: () => root,
    path: '/categories',
    component: SessionProbe,
  })
  const loginRoute = createRoute({
    getParentRoute: () => root,
    path: '/login',
    component: () => <p>Login screen</p>,
  })
  const router = createRouter({
    routeTree: root.addChildren([protectedRoute, loginRoute]),
    history: createMemoryHistory({ initialEntries: ['/categories'] }),
  })

  return render(
    <QueryClientProvider client={queryClient}>
      <SessionProvider>
        <RouterProvider router={router} />
      </SessionProvider>
    </QueryClientProvider>,
  )
}

it('keeps a dirty Category draft and pending upload recovery mounted through refresh unavailability', async () => {
  const user = userEvent.setup()
  let sessionMode: 'ok' | 'unavailable' | 'different-subject' | 'unauthorized' =
    'ok'
  let statusCalls = 0
  let createdIntents = 0
  server.use(
    http.get('*/bff/session', () => {
      if (sessionMode === 'unavailable')
        return HttpResponse.json({ status: 503 }, { status: 503 })
      if (sessionMode === 'unauthorized')
        return new HttpResponse(null, { status: 401 })

      return HttpResponse.json({
        subject: sessionMode === 'different-subject' ? subjectB : subjectA,
      } satisfies GetSession200)
    }),
    http.get('*/api/ecommerce/admin/categories/slug-suggestion', () =>
      HttpResponse.json({ slug: 'unsaved-demo' }),
    ),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.post('*/api/media/admin/media/upload-intents', async ({ request }) => {
      createdIntents++
      const body = (await request.json()) as {
        files: { clientFileId: string }[]
      }

      return HttpResponse.json(
        {
          items: [
            {
              clientFileId: body.files[0]!.clientFileId,
              intentId: 'pending-category-image',
              uploadUrl: 'https://api.cloudinary.com/v1_1/demo/image/upload',
              fields: {
                api_key: 'public',
                signature: 'signed',
                timestamp: '1',
              },
              expiresAt: '2099-01-01T00:15:00Z',
            },
          ],
        },
        { status: 201 },
      )
    }),
    http.post('https://api.cloudinary.com/v1_1/demo/image/upload', () =>
      HttpResponse.json({}),
    ),
    http.post('*/api/media/admin/media/upload-intents/complete', () =>
      HttpResponse.json({
        items: [{ intentId: 'pending-category-image', status: 'PENDING' }],
      }),
    ),
    http.post('*/api/media/admin/media/upload-intents/status', async () => {
      statusCalls++
      if (statusCalls > 5) await new Promise<void>(() => undefined)

      return HttpResponse.json({
        items: [{ intentId: 'pending-category-image', status: 'PENDING' }],
      })
    }),
  )
  renderProtectedEditor()

  await screen.findByRole('textbox', { name: 'Name' })
  const nameInput = screen.getByRole('textbox', { name: 'Name' })
  await user.type(nameInput, 'Unsaved demo')
  await user.upload(
    screen.getByLabelText('Choose a JPEG or PNG image'),
    new File(['image'], 'category.png', { type: 'image/png' }),
  )
  const resume = await screen.findByRole(
    'button',
    { name: 'Resume verification' },
    { timeout: 8000 },
  )
  expect(createdIntents).toBe(1)

  sessionMode = 'unavailable'
  await user.click(screen.getByRole('button', { name: 'Check session' }))
  await screen.findAllByText('Your session could not be checked.')
  expect(screen.getByRole('textbox', { name: 'Name' })).toBe(nameInput)
  expect(nameInput).toHaveValue('Unsaved demo')
  expect(screen.getByRole('button', { name: 'Resume verification' })).toBe(
    resume,
  )
  expect(nameInput.closest('[inert]')).toBeInTheDocument()

  sessionMode = 'ok'
  await user.click(
    within(screen.getByRole('dialog')).getByRole('button', {
      name: 'Try again',
    }),
  )
  await waitFor(() =>
    expect(screen.getByTestId('session-status')).toHaveTextContent(
      'authenticated',
    ),
  )
  expect(screen.getByRole('textbox', { name: 'Name' })).toBe(nameInput)
  expect(nameInput).toHaveValue('Unsaved demo')
  expect(screen.getByRole('button', { name: 'Resume verification' })).toBe(
    resume,
  )

  sessionMode = 'different-subject'
  await user.click(screen.getByRole('button', { name: 'Check session' }))
  await waitFor(() =>
    expect(screen.getByRole('textbox', { name: 'Name' })).not.toBe(nameInput),
  )
  expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('')

  sessionMode = 'unauthorized'
  await user.click(screen.getByRole('button', { name: 'Check session' }))
  expect(await screen.findByText('Login screen')).toBeInTheDocument()
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
}, 15000)

it('does not reveal protected Category content when the initial session check is unavailable', async () => {
  server.use(
    http.get('*/bff/session', () =>
      HttpResponse.json({ status: 503 }, { status: 503 }),
    ),
  )
  renderProtectedEditor()

  await waitFor(() =>
    expect(screen.getByTestId('session-status')).toHaveTextContent(
      'unavailable',
    ),
  )
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  expect(
    screen.queryByRole('textbox', { name: 'Name' }),
  ).not.toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
})

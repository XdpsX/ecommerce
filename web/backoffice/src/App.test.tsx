import i18n, { getPreferredLanguage, LANGUAGE_STORAGE_KEY } from './app/i18n'
import { AppProvider } from './app/providers/AppProvider'
import { clearPendingAuthorizationAttempt } from './features/auth/authorization'
import { server } from './test/server'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

let authenticated = true
let logoutCalls = 0
let sessionCalls = 0
const subject = '11111111-1111-4111-8111-111111111111'
function renderApp(initialPath = '/') {
  return render(<AppProvider initialPath={initialPath} />)
}
async function clickSignOut(user: ReturnType<typeof userEvent.setup>) {
  await user.click(
    await screen.findByRole('button', { name: /Account menu for/ }),
  )
  await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }))
}
beforeEach(async () => {
  await i18n.changeLanguage('en')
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
  localStorage.clear()
  sessionStorage.clear()
  clearPendingAuthorizationAttempt()
  document.documentElement.classList.remove('light', 'dark', 'system')
  authenticated = true
  logoutCalls = 0
  sessionCalls = 0
  server.use(
    http.get('*/bff/session', () => {
      sessionCalls++

      return authenticated
        ? HttpResponse.json({
            subject,
            displayName: 'Commerce Administrator',
            username: 'commerce.admin',
          })
        : new HttpResponse(null, { status: 401 })
    }),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/admin/categories/slug-suggestion', () =>
      HttpResponse.json({ slug: 'suggested-category' }),
    ),
  )
  vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(() => {
    logoutCalls++
  })
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.history.replaceState({}, '', '/')
})
describe('Backoffice authentication foundation', () => {
  it('opens the authenticated dashboard and starts top-level OIDC sign-out with CSRF', async () => {
    const user = userEvent.setup()
    renderApp()
    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Skip to content' }),
    ).toHaveAttribute('href', '#main-content')
    await clickSignOut(user)
    expect(logoutCalls).toBe(1)
    const form = document.querySelector<HTMLFormElement>(
      'form[action="/bff/logout"]',
    )
    expect(form?.method).toBe('post')
    expect(
      form?.querySelector<HTMLInputElement>('input[name="_csrf"]')?.value,
    ).toBe('csrf-test')
    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })
  it('protects the dashboard and omits the default return path', async () => {
    authenticated = false
    sessionStorage.setItem('backoffice.oidc-attempt-pending', '1')
    renderApp()
    await screen.findByRole('heading', { name: 'Sign in to your workspace' })
    expect(
      screen.queryByRole('heading', { name: 'Dashboard' }),
    ).not.toBeInTheDocument()
    expect(
      screen
        .getAllByRole('link', { name: 'Sign in' })
        .find((link) => link.getAttribute('href')?.startsWith('/oauth2/')),
    ).toHaveAttribute(
      'href',
      '/oauth2/authorization/identity?ui_locales=en&ui_theme=light',
    )
  })
  it('offers a working retry after Back restores an interrupted authorization page', async () => {
    authenticated = false
    const user = userEvent.setup()
    const navigate = vi.fn<(target: string) => void>()
    const authorization = await import('./features/auth/authorization')
    const startAuthorization = authorization.beginAuthorization
    const begin = vi
      .spyOn(authorization, 'beginAuthorization')
      .mockImplementation((url, explicit) =>
        startAuthorization(url, explicit, navigate),
      )
    renderApp('/brands?state=active#list')

    await waitFor(() => expect(navigate).toHaveBeenCalledTimes(1))
    expect(sessionStorage.getItem('backoffice.oidc-attempt-pending')).toBe('1')

    const pageShow = new Event('pageshow')
    Object.defineProperty(pageShow, 'persisted', { value: true })
    fireEvent(window, pageShow)

    await screen.findByRole('heading', { name: 'Sign in to your workspace' })
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Sign-in did not finish. You can safely try again.',
    )
    await user.click(screen.getByRole('link', { name: 'Sign in' }))

    expect(navigate).toHaveBeenCalledTimes(2)
    const retryUrl = new URL(navigate.mock.lastCall![0], window.location.origin)
    const retryDestination = new URL(
      retryUrl.searchParams.get('returnTo')!,
      window.location.origin,
    )
    expect(retryUrl.pathname).toBe('/oauth2/authorization/identity')
    expect(retryUrl.searchParams.get('ui_locales')).toBe('en')
    expect(retryDestination.searchParams.get('state')).toBe('active')
    expect(retryDestination.hash).toBe('#list')
    expect(begin).toHaveBeenCalledTimes(2)
    expect(sessionStorage.getItem('backoffice.oidc-attempt-pending')).toBe('1')

    const secondPageShow = new Event('pageshow')
    Object.defineProperty(secondPageShow, 'persisted', { value: true })
    fireEvent(window, secondPageShow)
    await user.click(screen.getByRole('link', { name: 'Sign in' }))

    expect(navigate).toHaveBeenCalledTimes(3)
    expect(sessionStorage.getItem('backoffice.oidc-attempt-pending')).toBe('1')
  })
  it('allows Sign in after Back restores the Login page following logout', async () => {
    authenticated = false
    const user = userEvent.setup()
    const navigate = vi.fn<(target: string) => void>()
    const authorization = await import('./features/auth/authorization')
    const startAuthorization = authorization.beginAuthorization
    const begin = vi
      .spyOn(authorization, 'beginAuthorization')
      .mockImplementation((url, explicit) =>
        startAuthorization(url, explicit, navigate),
      )
    renderApp('/login?logout=complete')

    await screen.findByRole('heading', { name: 'Sign in to your workspace' })
    await user.click(screen.getByRole('link', { name: 'Sign in' }))
    expect(navigate).toHaveBeenCalledTimes(1)

    const pageShow = new Event('pageshow')
    Object.defineProperty(pageShow, 'persisted', { value: true })
    fireEvent(window, pageShow)
    await user.click(screen.getByRole('link', { name: 'Sign in' }))

    expect(begin).toHaveBeenCalledTimes(2)
    expect(navigate).toHaveBeenCalledTimes(2)
    expect(sessionStorage.getItem('backoffice.oidc-attempt-pending')).toBe('1')
  })
  it('keeps the shell and session mounted when its presentation preference changes', async () => {
    const user = userEvent.setup()
    renderApp()

    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('navigation', { name: 'Breadcrumbs' }),
    ).toHaveTextContent('Dashboard')
    expect(
      screen.getByRole('button', { name: 'Function search coming soon' }),
    ).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Use dark theme' }))

    expect(
      await screen.findByRole('button', { name: 'Use light theme' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(sessionCalls).toBe(1)
  })
  it('keeps the checked session across protected route navigation', async () => {
    const user = userEvent.setup()
    renderApp()
    await screen.findByRole('heading', { name: 'Dashboard' })
    expect(sessionCalls).toBe(1)

    await user.click(screen.getByRole('button', { name: 'Categories' }))
    await user.click(screen.getByRole('link', { name: 'List' }))

    expect(
      await screen.findByRole('heading', { name: 'Categories' }),
    ).toBeInTheDocument()
    expect(sessionCalls).toBe(1)
  })
  it('uses the trusted display name and never renders the subject in the account menu', async () => {
    const user = userEvent.setup()
    renderApp()
    const trigger = await screen.findByRole('button', {
      name: 'Account menu for Commerce Administrator',
    })
    expect(trigger).toHaveTextContent('Commerce Administrator')
    await user.click(trigger)
    await screen.findByRole('menuitem', { name: 'Sign out' })
    expect(document.body).toHaveTextContent('Commerce Administrator')
    expect(document.body).toHaveTextContent('commerce.admin')
    expect(document.body).not.toHaveTextContent(subject)
  })
  it('uses the translated generic account label when older sessions have no profile claims', async () => {
    const user = userEvent.setup()
    server.use(http.get('*/bff/session', () => HttpResponse.json({ subject })))
    renderApp()
    const trigger = await screen.findByRole('button', {
      name: 'Account menu for Administrator',
    })
    await user.click(trigger)
    await screen.findByRole('menuitem', { name: 'Sign out' })
    expect(document.body).toHaveTextContent('Administrator')
    expect(document.body).not.toHaveTextContent(subject)
  })
  it('opens the Categories disclosure on direct child navigation and marks only that child active', async () => {
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 1,
          maxDepth: 8,
          categories: [],
        }),
      ),
    )
    renderApp('/categories/structure')
    await screen.findByRole('heading', { name: 'Category structure' })
    const disclosure = screen.getByRole('button', { name: 'Categories' })
    expect(disclosure).toHaveAttribute('aria-expanded', 'true')
    const navigation = screen.getByRole('navigation', {
      name: 'Primary navigation',
    })
    expect(
      within(navigation).getByRole('link', { name: 'Category structure' }),
    ).toHaveAttribute('aria-current', 'page')
    expect(
      within(navigation).getByRole('link', { name: 'List' }),
    ).not.toHaveAttribute('aria-current', 'page')
  })
  it('keeps the mobile drawer open when toggling Categories', async () => {
    const user = userEvent.setup()
    renderApp()
    await screen.findByRole('heading', { name: 'Dashboard' })
    await user.click(screen.getByRole('button', { name: 'Open navigation' }))
    const dialog = await screen.findByRole('dialog')
    const categories = within(dialog).getByRole('button', {
      name: 'Categories',
    })
    await user.click(categories)
    expect(categories).toHaveAttribute('aria-expanded', 'true')
    expect(dialog).toBeInTheDocument()
  })
  it.each([
    ['Dashboard', '/'],
    ['List', '/categories'],
  ])(
    'closes the mobile drawer when choosing the current %s destination',
    async (label, path) => {
      const user = userEvent.setup()
      server.use(
        http.get('*/api/ecommerce/admin/categories', () =>
          HttpResponse.json({
            content: [],
            totalElements: 0,
            totalPages: 0,
            number: 0,
            size: 20,
          }),
        ),
        http.get('*/api/ecommerce/admin/categories/structure', () =>
          HttpResponse.json({
            structureRevision: 1,
            maxDepth: 8,
            categories: [],
          }),
        ),
      )
      renderApp(path)
      await screen.findByRole('heading', {
        name: path === '/' ? 'Dashboard' : 'Categories',
      })
      await user.click(screen.getByRole('button', { name: 'Open navigation' }))
      const dialog = await screen.findByRole('dialog')
      await user.click(within(dialog).getByRole('link', { name: label }))
      await waitFor(() =>
        expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
      )
      expect(
        screen.getByRole('heading', {
          name: path === '/' ? 'Dashboard' : 'Categories',
        }),
      ).toBeInTheDocument()
    },
  )
  it('keeps the mobile drawer open when dirty-form navigation is rejected', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories', () =>
        HttpResponse.json({
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
          size: 20,
        }),
      ),
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 1,
          maxDepth: 8,
          categories: [],
        }),
      ),
    )
    renderApp('/categories')
    await screen.findByRole('heading', { name: 'Categories' })
    await user.click(
      await screen.findByRole('button', { name: 'New category' }),
    )
    const name = await screen.findByRole('textbox', { name: 'Name' })
    await user.type(name, 'Unsaved draft')
    await user.click(screen.getByRole('button', { name: 'Open navigation' }))
    const drawer = await screen.findByRole('dialog', {
      name: 'Primary navigation',
    })
    await user.click(within(drawer).getByRole('link', { name: 'Dashboard' }))
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'Discard unsaved changes?',
    )
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    expect(drawer).toBeInTheDocument()
    expect(name).toHaveValue('Unsaved draft')
  })
  it('keeps authenticated users out of guest-only login', async () => {
    renderApp('/login')
    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'Sign in to your workspace' }),
    ).not.toBeInTheDocument()
  })
  it('rejects an external return destination', async () => {
    authenticated = false
    renderApp('/login?returnTo=https%3A%2F%2Fevil.example')
    await screen.findByRole('heading', { name: 'Sign in to your workspace' })
    expect(
      screen
        .getAllByRole('link', { name: 'Sign in' })
        .find((link) => link.getAttribute('href')?.startsWith('/oauth2/')),
    ).toHaveAttribute(
      'href',
      '/oauth2/authorization/identity?ui_locales=en&ui_theme=light',
    )
  })
  it('forwards the selected locale and retains only a non-default return path', async () => {
    authenticated = false
    const user = userEvent.setup()
    renderApp('/login?returnTo=%2Forders%3Fstate%3Dpending%23today')
    await screen.findByRole('heading', { name: 'Sign in to your workspace' })

    const signIn = screen
      .getAllByRole('link', { name: 'Sign in' })
      .find((link) => link.getAttribute('href')?.startsWith('/oauth2/'))!
    const englishAuthorization = new URL(
      signIn.getAttribute('href')!,
      window.location.origin,
    )
    expect(englishAuthorization.searchParams.get('ui_locales')).toBe('en')
    expect(englishAuthorization.searchParams.get('ui_theme')).toBe('light')
    expect(englishAuthorization.searchParams.get('returnTo')).toBe(
      '/orders?state=pending#today',
    )

    await user.click(screen.getByRole('combobox', { name: 'Language' }))
    await waitFor(() =>
      expect(screen.getByRole('option', { name: 'English' })).toHaveFocus(),
    )
    await user.keyboard('{ArrowDown}')
    await waitFor(() =>
      expect(screen.getByRole('option', { name: 'Vietnamese' })).toHaveFocus(),
    )
    await user.keyboard('{Enter}')
    const vietnameseAuthorization = new URL(
      screen
        .getAllByRole('link', { name: 'Đăng nhập' })
        .find((link) => link.getAttribute('href')?.startsWith('/oauth2/'))!
        .getAttribute('href')!,
      window.location.origin,
    )
    expect(vietnameseAuthorization.searchParams.get('ui_locales')).toBe('vi')
    expect(vietnameseAuthorization.searchParams.get('ui_theme')).toBe('light')
    expect(vietnameseAuthorization.searchParams.get('returnTo')).toBe(
      '/orders?state=pending#today',
    )
  })
  it('accepts an old explicit root return path but emits a clean OAuth URL', async () => {
    authenticated = false
    renderApp('/login?returnTo=%2F')
    await screen.findByRole('heading', { name: 'Sign in to your workspace' })

    const authorization = new URL(
      screen
        .getAllByRole('link', { name: 'Sign in' })
        .find((link) => link.getAttribute('href')?.startsWith('/oauth2/'))!
        .getAttribute('href')!,
      window.location.origin,
    )
    expect(authorization.searchParams.get('ui_locales')).toBe('en')
    expect(authorization.searchParams.get('ui_theme')).toBe('light')
    expect(authorization.searchParams.has('returnTo')).toBe(false)
  })
  it('hides private content until a pending session is resolved', async () => {
    sessionStorage.setItem('backoffice.oidc-attempt-pending', '1')
    let release: (() => void) | undefined
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    server.use(
      http.get('*/bff/session', async () => {
        await gate

        return new HttpResponse(null, { status: 401 })
      }),
    )
    renderApp()
    expect(await screen.findByRole('status')).toHaveAccessibleName(
      'Checking your session…',
    )
    expect(
      screen.queryByRole('heading', { name: 'Dashboard' }),
    ).not.toBeInTheDocument()
    release?.()
    expect(
      await screen.findByRole('heading', { name: 'Sign in to your workspace' }),
    ).toBeInTheDocument()
  })
  it('offers retry on infrastructure failure without pretending logout', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/bff/session', () => new HttpResponse(null, { status: 503 })),
    )
    renderApp()
    expect(
      await screen.findByRole('heading', {
        name: 'Your session could not be checked.',
      }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', { name: 'Sign in to your workspace' }),
    ).not.toBeInTheDocument()
    server.use(http.get('*/bff/session', () => HttpResponse.json({ subject })))
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
  })
  it('keeps the current session when obtaining the logout CSRF token fails', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/bff/csrf', () => new HttpResponse(null, { status: 503 })),
    )
    renderApp()
    await clickSignOut(user)
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Sign-out was not confirmed',
    )
    expect(
      await screen.findByRole('heading', { name: 'Dashboard' }),
    ).toBeInTheDocument()
    expect(logoutCalls).toBe(0)
  })
  it('preserves the dirty category draft when sign-out navigation is cancelled', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories', () =>
        HttpResponse.json({
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
          size: 20,
        }),
      ),
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 1,
          maxDepth: 8,
          categories: [],
        }),
      ),
    )
    renderApp('/categories')
    await user.click(
      await screen.findByRole('button', { name: 'New category' }),
    )
    const name = await screen.findByRole('textbox', { name: 'Name' })
    await user.type(name, 'Unsaved draft')
    await user.click(
      await screen.findByRole('button', { name: /Account menu for/ }),
    )
    await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }))
    expect(await screen.findByRole('alertdialog')).toHaveTextContent(
      'Discard unsaved changes?',
    )
    await user.click(screen.getByRole('button', { name: 'Keep editing' }))
    expect(name).toHaveValue('Unsaved draft')
    expect(logoutCalls).toBe(0)
  })
  it('supports accessible mobile navigation and English/Vietnamese persistence', async () => {
    const user = userEvent.setup()
    server.use(
      http.get('*/api/ecommerce/admin/categories', () =>
        HttpResponse.json({
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
          size: 20,
        }),
      ),
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 1,
          maxDepth: 8,
          categories: [],
        }),
      ),
    )
    renderApp()
    await screen.findByRole('heading', { name: 'Dashboard' })
    const toggle = screen.getByRole('button', { name: 'Open navigation' })
    await user.click(toggle)
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toBeInTheDocument()
    expect(
      within(dialog).getByRole('button', { name: /Account menu for/ }),
    ).toBeInTheDocument()
    expect(
      screen.getAllByRole('button', { name: /Account menu for/ }),
    ).toHaveLength(1)
    expect(
      within(dialog).getByRole('navigation', {
        name: 'Primary navigation',
      }),
    ).toBeInTheDocument()
    await user.keyboard('{Escape}')
    await waitFor(() =>
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
    )
    expect(toggle).toHaveFocus()
    await user.click(toggle)
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', {
        name: 'Categories',
      }),
    )
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('link', {
        name: 'List',
      }),
    )
    await waitFor(() =>
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
    )
    expect(
      await screen.findByRole('heading', { name: 'Categories' }),
    ).toBeInTheDocument()
    await user.click(screen.getByRole('combobox', { name: 'Language' }))
    await waitFor(() =>
      expect(screen.getByRole('option', { name: 'English' })).toHaveFocus(),
    )
    await user.keyboard('{ArrowDown}')
    await waitFor(() =>
      expect(screen.getByRole('option', { name: 'Vietnamese' })).toHaveFocus(),
    )
    await user.keyboard('{Enter}')
    await waitFor(() => expect(i18n.language).toBe('vi'))
    expect(localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('vi')
    expect(
      screen.getByRole('combobox', { name: 'Ngôn ngữ' }),
    ).toHaveTextContent('Tiếng Việt')
    expect(
      screen.getByRole('button', { name: 'Tìm chức năng (sắp ra mắt)' }),
    ).toBeDisabled()
    expect(
      screen.getByRole('button', { name: 'Dùng giao diện tối' }),
    ).toBeInTheDocument()
    const breadcrumbs = screen.getByRole('navigation', { name: 'Đường dẫn' })
    expect(
      within(breadcrumbs).getByText('Danh mục hàng hóa'),
    ).not.toHaveAttribute('aria-current')
    expect(within(breadcrumbs).getByText('Danh mục')).toHaveAttribute(
      'aria-current',
      'page',
    )
    expect(document.documentElement.lang).toBe('vi')
    expect(localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('vi')
    expect(getPreferredLanguage(localStorage)).toBe('vi')
    await user.click(screen.getByRole('button', { name: 'Mở điều hướng' }))
    await user.keyboard('{Escape}')
    await waitFor(() =>
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument(),
    )
    await user.click(screen.getByRole('button', { name: /Danh mục tài khoản/ }))
    await user.click(await screen.findByRole('menuitem', { name: 'Đăng xuất' }))
    expect(logoutCalls).toBe(1)
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'fr')
    expect(getPreferredLanguage(localStorage)).toBe('en')
  })
  it('falls back to English resources and translates not-found states', async () => {
    i18n.addResource('en', 'common', 'fallbackProbe', 'English fallback')
    expect(i18n.t('fallbackProbe', { lng: 'vi', ns: 'common' })).toBe(
      'English fallback',
    )
    await i18n.changeLanguage('vi')
    renderApp('/missing')
    expect(
      await screen.findByRole('heading', { name: /Không tìm thấy trang này/ }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: /bảng điều khiển/i }),
    ).toHaveAttribute('href', '/')
    expect(i18n.t('routeError.title', { ns: 'common' })).toBe(
      'Không thể hiển thị trang này.',
    )
  })
  it('rejects a malformed session payload instead of authenticating it', async () => {
    server.use(
      http.get('*/bff/session', () => HttpResponse.json({ subject: null })),
    )
    renderApp()
    expect(
      await screen.findByRole('heading', {
        name: 'Your session could not be checked.',
      }),
    ).toBeInTheDocument()
    await waitFor(() =>
      expect(
        screen.queryByRole('heading', { name: 'Dashboard' }),
      ).not.toBeInTheDocument(),
    )
  })
})

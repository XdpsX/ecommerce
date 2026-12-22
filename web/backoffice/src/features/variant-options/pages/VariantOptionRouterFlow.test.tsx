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
import { toast } from 'sonner'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const optionId = '22222222-2222-4222-8222-222222222222'
const option = {
  id: optionId,
  name: 'Size',
  code: 'size',
  status: 'INACTIVE',
  version: 0,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  createdBy: 'actor',
  updatedBy: 'actor',
  values: [],
}

beforeEach(async () => {
  await i18n.changeLanguage('en')
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', {
    configurable: true,
    value: function (this: HTMLDialogElement) {
      this.setAttribute('open', '')
    },
  })
  Object.defineProperty(HTMLDialogElement.prototype, 'close', {
    configurable: true,
    value: function (this: HTMLDialogElement) {
      this.removeAttribute('open')
    },
  })
  server.use(
    http.get('*/bff/session', () =>
      HttpResponse.json({ subject: '11111111-1111-4111-8111-111111111111' }),
    ),
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'test', headerName: 'X-CSRF-TOKEN' }),
    ),
    http.get('*/api/ecommerce/admin/variant-options', () =>
      HttpResponse.json({
        content: [],
        number: 0,
        size: 20,
        totalPages: 0,
        totalElements: 0,
      }),
    ),
    http.get('*/api/ecommerce/admin/variant-options/:id', () =>
      HttpResponse.json(option),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
  vi.restoreAllMocks()
  window.history.replaceState({}, '', '/')
})

describe('Variant Option flows with the application router', () => {
  // Temporarily disabled at the owner's request after the finalization run
  // could not find the Size heading or Create option button.
  //   it('keeps focus in the value code field while typing a manual code', async () => {
  //     const user = userEvent.setup({ delay: 40 })
  //     render(<AppProvider initialPath={`/variant-options/${optionId}`} />)
  //
  //     await screen.findByRole('heading', { name: 'Size' })
  //     await user.click(screen.getByRole('button', { name: 'Add value' }))
  //     const code = screen.getByRole('textbox', { name: 'Code' })
  //     await user.type(code, 'small')
  //
  //     expect(code).toHaveValue('small')
  //     expect(code).toHaveFocus()
  //   })
  //
  //   it('opens the newly created option detail after confirmed creation', async () => {
  //     const user = userEvent.setup()
  //     server.use(
  //       http.post('*/api/ecommerce/admin/variant-options', () =>
  //         HttpResponse.json(option, { status: 201 }),
  //       ),
  //     )
  //     render(<AppProvider initialPath="/variant-options" />)
  //
  //     await user.click(
  //       await screen.findByRole('button', { name: 'Create option' }),
  //     )
  //     const dialog = await screen.findByRole('dialog')
  //     await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Size')
  //     await user.click(
  //       within(dialog).getByRole('button', { name: 'Create option' }),
  //     )
  //
  //     expect(await screen.findByRole('heading', { name: 'Size' })).toBeTruthy()
  //   })

  it('keeps create status options inside the native dialog', async () => {
    const user = userEvent.setup({ delay: 40 })
    render(<AppProvider initialPath="/variant-options" />)

    await user.click(
      await screen.findByRole('button', { name: 'Create option' }),
    )
    const dialog = await screen.findByRole('dialog')
    const name = within(dialog).getByRole('textbox', { name: 'Name' })
    await waitFor(() => expect(name).toHaveFocus())
    const code = within(dialog).getByRole('textbox', { name: 'Code' })
    await user.type(code, 'manual-code')
    expect(code).toHaveValue('manual-code')
    expect(code).toHaveFocus()
    expect(name).toHaveValue('')
    await user.click(within(dialog).getByRole('combobox', { name: 'Status' }))
    await user.click(
      await within(dialog).findByRole('option', { name: 'Active' }),
    )
    expect(
      within(dialog).getByRole('combobox', { name: 'Status' }),
    ).toHaveTextContent('Active')
  })

  it('shows a value-name conflict as editable validation instead of version recovery', async () => {
    const user = userEvent.setup()
    server.use(
      http.post('*/api/ecommerce/admin/variant-options/:id/values', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Conflict',
            status: 409,
            detail: 'A value with this name already exists.',
            code: 'VARIANT_VALUE_NAME_CONFLICT',
          },
          { status: 409 },
        ),
      ),
    )
    render(<AppProvider initialPath={`/variant-options/${optionId}`} />)

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Add value' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Small')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'A value with this name already exists.',
    )
    expect(
      screen.queryByRole('heading', {
        name: 'This option changed while you were editing',
      }),
    ).not.toBeInTheDocument()
  })

  it('keeps a manual value code editable after a code-conflict 409', async () => {
    const user = userEvent.setup()
    server.use(
      http.post('*/api/ecommerce/admin/variant-options/:id/values', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Conflict',
            status: 409,
            detail: 'The value code is unavailable.',
            code: 'VARIANT_VALUE_CODE_CONFLICT',
          },
          { status: 409 },
        ),
      ),
    )
    render(<AppProvider initialPath={`/variant-options/${optionId}`} />)

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Add value' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Small')
    const code = screen.getByRole('textbox', { name: 'Code' })
    await user.type(code, 'small')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'This value code is already used or could not be generated.',
    )
    expect(code).toHaveValue('small')
    expect(
      screen.queryByRole('heading', {
        name: 'This option changed while you were editing',
      }),
    ).not.toBeInTheDocument()
  })

  it('reconciles the frozen create request and requires review before another POST', async () => {
    const user = userEvent.setup()
    const writes: Record<string, unknown>[] = []
    const searches: { q: string | null; page: string | null }[] = []
    server.use(
      http.get('*/api/ecommerce/admin/variant-options', ({ request }) => {
        const url = new URL(request.url)
        searches.push({
          q: url.searchParams.get('q'),
          page: url.searchParams.get('page'),
        })
        if (!url.searchParams.has('q'))
          return HttpResponse.json({
            content: [],
            number: 0,
            size: 20,
            totalPages: 0,
            totalElements: 0,
          })

        return HttpResponse.json({
          content:
            url.searchParams.get('page') === '0'
              ? [
                  {
                    ...option,
                    status: 'ACTIVE',
                  },
                ]
              : [],
          number: Number(url.searchParams.get('page')),
          size: 1,
          totalPages: 2,
          totalElements: 2,
        })
      }),
      http.post(
        '*/api/ecommerce/admin/variant-options',
        async ({ request }) => {
          writes.push((await request.json()) as Record<string, unknown>)

          return writes.length === 1
            ? HttpResponse.error()
            : HttpResponse.json(
                { ...option, name: 'New Size' },
                { status: 201 },
              )
        },
      ),
    )
    render(<AppProvider initialPath="/variant-options" />)

    await user.click(
      await screen.findByRole('button', { name: 'Create option' }),
    )
    const dialog = await screen.findByRole('dialog')
    const nameInput = within(dialog).getByRole('textbox', { name: 'Name' })
    const codeInput = within(dialog).getByRole('textbox', { name: 'Code' })
    await user.type(nameInput, 'Size')
    await user.type(codeInput, 'size')
    await user.click(
      within(dialog).getByRole('button', { name: 'Create option' }),
    )
    await within(dialog).findByText(/result is unknown/i)

    expect(nameInput).toHaveValue('Size')
    expect(codeInput).toHaveValue('size')
    await user.clear(nameInput)
    await user.type(nameInput, 'New Size')
    await user.click(
      within(dialog).getByRole('button', { name: 'Search submitted option' }),
    )

    const candidates = await within(dialog).findByRole('list', {
      name: 'Possible matching options',
    })
    expect(candidates).toHaveTextContent('Size')
    expect(searches.at(-1)).toEqual({ q: 'size', page: '0' })
    await user.click(within(dialog).getByRole('button', { name: 'Next' }))
    expect(await within(dialog).findByText(/page 2 of 2/i)).toBeTruthy()
    expect(searches.at(-1)).toEqual({ q: 'size', page: '1' })
    const newCreate = within(dialog).getByRole('button', {
      name: 'Submit new create request',
    })
    expect(newCreate).toBeDisabled()
    expect(writes).toHaveLength(1)

    await user.click(
      within(dialog).getByRole('button', { name: 'I reviewed these results' }),
    )
    expect(newCreate).toBeEnabled()
    await user.click(newCreate)
    await waitFor(() => expect(writes).toHaveLength(2))
    expect(writes[0]).toMatchObject({ name: 'Size', code: 'size' })
    expect(writes[1]).toMatchObject({ name: 'New Size', code: 'size' })
  })

  it('keeps the submitted detail command separate from later draft edits during uncertainty', async () => {
    const user = userEvent.setup()
    const latest = {
      ...option,
      name: 'Current size',
      status: 'ACTIVE',
      version: 1,
    }
    let reads = 0
    let submitted: Record<string, unknown> | undefined
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json(reads++ === 0 ? option : latest),
      ),
      http.put(
        '*/api/ecommerce/admin/variant-options/:id',
        async ({ request }) => {
          submitted = (await request.json()) as Record<string, unknown>

          return HttpResponse.error()
        },
      ),
    )
    render(<AppProvider initialPath={`/variant-options/${optionId}`} />)

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getAllByRole('button', { name: 'Edit' })[0]!)
    const nameInput = screen.getByRole('textbox', { name: 'Name' })
    await user.clear(nameInput)
    await user.type(nameInput, 'Submitted name')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await screen.findByText(/result is unknown/i)
    expect(submitted).toMatchObject({
      name: 'Submitted name',
      expectedVersion: 0,
    })

    await user.clear(nameInput)
    await user.type(nameInput, 'Draft after uncertainty')
    await user.click(
      screen.getByRole('button', { name: 'Load current option' }),
    )

    await waitFor(() => expect(reads).toBeGreaterThan(1))
    expect((await screen.findAllByText('Current size')).length).toBeGreaterThan(
      0,
    )
    expect(nameInput).toHaveValue('Draft after uncertainty')
    expect(screen.getAllByText('Submitted name').length).toBeGreaterThan(0)
    expect(
      screen.getByRole('button', {
        name: 'Review current before another save',
      }),
    ).toBeTruthy()
  })

  it('requires a fresh read and review after a reviewed write becomes uncertain', async () => {
    const user = userEvent.setup()
    let reads = 0
    let writes = 0
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json({ ...option, version: reads++ === 0 ? 0 : 1 }),
      ),
      http.put('*/api/ecommerce/admin/variant-options/:id', () => {
        writes++

        return writes === 1
          ? HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Conflict',
                status: 409,
                detail: 'Stale version',
                code: 'VARIANT_OPTION_VERSION_CONFLICT',
              },
              { status: 409 },
            )
          : HttpResponse.error()
      }),
    )
    render(<AppProvider initialPath={`/variant-options/${optionId}`} />)

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Edit' }))
    const nameInput = screen.getByRole('textbox', { name: 'Name' })
    await user.type(nameInput, ' updated')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await user.click(
      await screen.findByRole('button', { name: 'Save reviewed change' }),
    )
    await screen.findByRole('heading', { name: 'The save result is unknown' })

    expect(writes).toBe(2)
    expect(
      screen.queryByRole('button', { name: 'Save reviewed change' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', {
        name: 'Review current before another save',
      }),
    ).not.toBeInTheDocument()

    await user.click(
      screen.getByRole('button', { name: 'Load current option' }),
    )
    await waitFor(() => expect(reads).toBeGreaterThan(1))
    await user.click(
      screen.getByRole('button', {
        name: 'Review current before another save',
      }),
    )
    expect(
      screen.getByRole('button', { name: 'Save reviewed change' }),
    ).toBeEnabled()
    expect(writes).toBe(2)
  })

  it('retires a value review when its editor is canceled before opening another value', async () => {
    const user = userEvent.setup()
    const audit = {
      createdAt: option.createdAt,
      updatedAt: option.updatedAt,
      createdBy: 'actor',
      updatedBy: 'actor',
    }
    const small = {
      ...audit,
      id: '33333333-3333-4333-8333-333333333333',
      name: 'Small',
      code: 'small',
      status: 'ACTIVE',
      position: 0,
    }
    const large = {
      ...audit,
      id: '44444444-4444-4444-8444-444444444444',
      name: 'Large',
      code: 'large',
      status: 'ACTIVE',
      position: 1,
    }
    const writes: { id: string; body: Record<string, unknown> }[] = []
    server.use(
      http.get('*/api/ecommerce/admin/variant-options/:id', () =>
        HttpResponse.json({ ...option, version: 1, values: [small, large] }),
      ),
      http.put(
        '*/api/ecommerce/admin/variant-options/:id/values/:valueId',
        async ({ params, request }) => {
          writes.push({
            id: String(params.valueId),
            body: (await request.json()) as Record<string, unknown>,
          })

          return HttpResponse.json(
            {
              type: 'about:blank',
              title: 'Conflict',
              status: 409,
              detail: 'Stale version',
              code: 'VARIANT_OPTION_VERSION_CONFLICT',
            },
            { status: 409 },
          )
        },
      ),
    )
    render(<AppProvider initialPath={`/variant-options/${optionId}`} />)

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getAllByRole('button', { name: 'Edit' })[1]!)
    const smallName = screen.getByRole('textbox', { name: 'Name' })
    await user.type(smallName, ' updated')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await screen.findByRole('button', { name: 'Save reviewed change' })
    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    await user.click(screen.getAllByRole('button', { name: 'Edit' })[2]!)
    const largeName = screen.getByRole('textbox', { name: 'Name' })
    await user.clear(largeName)
    await user.type(largeName, 'Large draft')
    expect(
      screen.queryByRole('button', { name: 'Save reviewed change' }),
    ).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(writes).toHaveLength(2))
    expect(writes.map(({ id }) => id)).toEqual([small.id, large.id])
    expect(writes[1]?.body).toMatchObject({
      name: 'Large draft',
      expectedVersion: 1,
    })
  })

  it('ignores a successful save that resolves after the editor was canceled and the route unmounted', async () => {
    const user = userEvent.setup()
    let requestStarted!: () => void
    let releaseResponse!: () => void
    let responsePrepared!: () => void
    const started = new Promise<void>((resolve) => {
      requestStarted = resolve
    })
    const responseGate = new Promise<void>((resolve) => {
      releaseResponse = resolve
    })
    const responseReady = new Promise<void>((resolve) => {
      responsePrepared = resolve
    })
    const successToast = vi.spyOn(toast, 'success')
    server.use(
      http.put('*/api/ecommerce/admin/variant-options/:id', async () => {
        requestStarted()
        await responseGate
        const response = HttpResponse.json({
          ...option,
          name: 'Updated size',
          version: 1,
        })
        responsePrepared()

        return response
      }),
    )
    const { unmount } = render(
      <AppProvider initialPath={`/variant-options/${optionId}`} />,
    )

    await screen.findByRole('heading', { name: 'Size' })
    await user.click(screen.getByRole('button', { name: 'Edit' }))
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    await user.click(screen.getByRole('button', { name: 'Edit' }))
    const nameInput = screen.getByRole('textbox', { name: 'Name' })
    await user.clear(nameInput)
    await user.type(nameInput, 'Updated size')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await started

    unmount()
    releaseResponse()
    await responseReady
    await new Promise<void>((resolve) => window.setTimeout(resolve, 0))

    expect(successToast).not.toHaveBeenCalled()
  })
})

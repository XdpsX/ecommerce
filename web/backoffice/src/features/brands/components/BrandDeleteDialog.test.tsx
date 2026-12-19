import { BrandDeleteDialog } from './BrandDeleteDialog'
import i18n from '@/app/i18n'
import type { Brand } from '@/shared/api/generated/model'
import { renderWithRouter } from '@/test/renderWithRouter'
import { server } from '@/test/server'
import { cleanup, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const brand: Brand = {
  id: '22222222-2222-4222-8222-222222222222',
  name: 'Acme',
  slug: 'acme',
  description: null,
  logoAssetId: null,
  logo: null,
  status: 'INACTIVE',
  visibility: 'PRIVATE',
  effectivelyVisible: false,
  version: 0,
  createdAt: '2026-01-01T00:00:00Z',
  createdBy: 'actor',
  updatedAt: '2026-01-01T00:00:00Z',
  updatedBy: 'actor',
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
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    ),
  )
})

afterEach(() => {
  cleanup()
  server.resetHandlers()
})

describe('BrandDeleteDialog', () => {
  it('reconciles a lost delete response without claiming success or offering an immediate retry', async () => {
    const user = userEvent.setup()
    const onDeleted = vi.fn()
    let deleted = false
    server.use(
      http.delete(`*/api/ecommerce/admin/brands/${brand.id}`, () => {
        deleted = true

        return HttpResponse.error()
      }),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        deleted
          ? HttpResponse.json(
              { status: 404, code: 'BRAND_NOT_FOUND' },
              { status: 404 },
            )
          : HttpResponse.json(brand),
      ),
    )
    renderWithRouter(
      <BrandDeleteDialog
        brand={brand}
        onClose={vi.fn()}
        onDeleted={onDeleted}
      />,
    )

    await user.click(screen.getByRole('button', { name: /^Delete$/ }))
    expect(await screen.findByText(/delete result is uncertain/i)).toBeVisible()
    expect(
      screen.getByRole('button', { name: 'Check current state' }),
    ).toBeEnabled()
    expect(screen.queryByRole('button', { name: /^Delete$/ })).toBeNull()

    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )
    expect(
      await screen.findByText(/does not prove this delete request removed it/i),
    ).toBeVisible()
    expect(onDeleted).not.toHaveBeenCalled()
  })

  it('keeps the delete uncertain when the reconciliation read is unavailable', async () => {
    const user = userEvent.setup()
    server.use(
      http.delete(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.error(),
      ),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(
          { status: 503, code: 'SERVICE_UNAVAILABLE' },
          { status: 503 },
        ),
      ),
    )
    renderWithRouter(
      <BrandDeleteDialog brand={brand} onClose={vi.fn()} onDeleted={vi.fn()} />,
    )

    await user.click(screen.getByRole('button', { name: /^Delete$/ }))
    await screen.findByText(/delete result is uncertain/i)
    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )

    expect(
      await screen.findByText(/could not check the current brand/i),
    ).toBeVisible()
    expect(screen.getByText(/delete result is still uncertain/i)).toBeVisible()
    expect(screen.queryByRole('button', { name: /^Delete$/ })).toBeNull()
  })

  it('requires a new confirmation against the current version when reconciliation finds the brand', async () => {
    const user = userEvent.setup()
    const onDeleted = vi.fn()
    const current = { ...brand, name: 'Acme current', version: 1 }
    const expectedVersions: string[] = []
    server.use(
      http.delete(`*/api/ecommerce/admin/brands/${brand.id}`, ({ request }) => {
        expectedVersions.push(
          new URL(request.url).searchParams.get('expectedVersion') ?? '',
        )

        return expectedVersions.length === 1
          ? HttpResponse.error()
          : new HttpResponse(null, { status: 204 })
      }),
      http.get(`*/api/ecommerce/admin/brands/${brand.id}`, () =>
        HttpResponse.json(current),
      ),
    )
    renderWithRouter(
      <BrandDeleteDialog
        brand={brand}
        onClose={vi.fn()}
        onDeleted={onDeleted}
      />,
    )

    await user.click(screen.getByRole('button', { name: /^Delete$/ }))
    await screen.findByText(/delete result is uncertain/i)
    await user.click(
      screen.getByRole('button', { name: 'Check current state' }),
    )
    expect(
      await screen.findByText(
        /currently exists as Acme current \(version 1\)/i,
      ),
    ).toBeVisible()
    expect(screen.getByText(/confirmation uses version 1/)).toBeVisible()

    await user.click(screen.getByRole('button', { name: /^Delete$/ }))
    await waitFor(() => expect(onDeleted).toHaveBeenCalledOnce())
    expect(expectedVersions).toEqual(['0', '1'])
  })
})

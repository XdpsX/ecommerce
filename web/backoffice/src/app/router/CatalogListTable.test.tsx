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
import { afterEach, beforeEach, expect, it } from 'vitest'

beforeEach(async () => {
  await i18n.changeLanguage('en')
  localStorage.clear()
  server.use(
    http.get('*/bff/session', () =>
      HttpResponse.json({ subject: '11111111-1111-4111-8111-111111111111' }),
    ),
  )
})
afterEach(() => {
  cleanup()
  server.resetHandlers()
})

it.each(['categories', 'brands'] as const)(
  'keeps %s server queries in sync with Table sort and page controls',
  async (feature) => {
    const user = userEvent.setup()
    const requests: URLSearchParams[] = []
    const rows = ['Zulu', 'Alpha'].map((name, index) => ({
      id: `${index + 2}2222222-2222-4222-8222-222222222222`,
      name,
      slug: name.toLowerCase(),
      description: null,
      parentId: null,
      imageAssetId: null,
      logoAssetId: null,
      status: 'ACTIVE',
      visibility: 'PUBLIC',
      effectivelyVisible: true,
      displayOrder: index,
      version: 0,
      structureRevision: 1,
      breadcrumb: [name],
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
      createdBy: 'actor',
      updatedBy: 'actor',
    }))
    server.use(
      http.get(`*/api/ecommerce/admin/${feature}`, ({ request }) => {
        const params = new URL(request.url).searchParams
        requests.push(params)

        return HttpResponse.json({
          content: rows,
          totalElements: 60,
          totalPages: 3,
          number: Number(params.get('page')),
          size: 20,
        })
      }),
    )
    server.use(
      http.get('*/api/ecommerce/admin/categories/structure', () =>
        HttpResponse.json({
          structureRevision: 1,
          maxDepth: 3,
          categories: rows.map((category) => ({
            category,
            depth: 1,
            effectivelyVisible: true,
          })),
        }),
      ),
    )
    render(
      <AppProvider
        initialPath={`/${feature}?page=1&size=20&q=kept&status=ACTIVE`}
      />,
    )
    const table = await screen.findByRole('table')
    expect(
      within(table)
        .getAllByRole('rowheader')
        .map((cell) => cell.textContent),
    ).toEqual(['Zuluzulu', 'Alphaalpha'])
    await user.click(screen.getByRole('button', { name: 'Next' }))
    await waitFor(() => expect(requests.at(-1)?.get('page')).toBe('2'))
    await screen.findByRole('table')
    await user.click(screen.getByRole('button', { name: 'Name' }))
    await waitFor(() => {
      expect(requests.at(-1)?.get('sortBy')).toBe('name')
      expect(requests.at(-1)?.get('sortDirection')).toBe('asc')
      expect(requests.at(-1)?.get('page')).toBe('0')
    })
    expect(requests.at(-1)?.get('q')).toBe('kept')
    expect(requests.at(-1)?.get('status')).toBe('ACTIVE')
    await screen.findByRole('table')
    expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute(
      'aria-sort',
      'ascending',
    )
    await user.click(screen.getByRole('button', { name: 'Name' }))
    await waitFor(() =>
      expect(requests.at(-1)?.get('sortDirection')).toBe('desc'),
    )
    await screen.findByRole('table')
    await user.click(screen.getByRole('button', { name: 'Updated' }))
    await waitFor(() => {
      expect(requests.at(-1)?.get('sortBy')).toBe('updatedAt')
      expect(requests.at(-1)?.get('sortDirection')).toBe(
        feature === 'categories' ? 'desc' : 'asc',
      )
    })
  },
)

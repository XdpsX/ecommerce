import { useCategoryParentSearch } from './useCategoryParentSearch'
import { server } from '@/test/server'
import { TestQueryProvider } from '@/test/TestQueryProvider'
import { cleanup, renderHook, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it } from 'vitest'

afterEach(cleanup)

describe('category parent search', () => {
  it('debounces input and keeps prior results until the next query settles', async () => {
    const requests: string[] = []
    let finishSecond!: () => void
    server.use(
      http.get(
        '*/api/ecommerce/admin/categories/parent-candidates',
        async ({ request }) => {
          const query = new URL(request.url).searchParams.get('q') ?? ''
          requests.push(query)
          if (query === 'Books') {
            await new Promise<void>((resolve) => {
              finishSecond = resolve
            })
          }

          return HttpResponse.json({
            content: [
              {
                id: query,
                name: query,
                breadcrumb: [query],
                depth: 1,
                version: 1,
              },
            ],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 20,
          })
        },
      ),
    )
    const { result, rerender } = renderHook(
      ({ search }) =>
        useCategoryParentSearch(search, undefined, Boolean(search)),
      { initialProps: { search: '' }, wrapper: TestQueryProvider },
    )
    rerender({ search: 'Aud' })
    rerender({ search: 'Audio' })
    await waitFor(() => expect(result.current.settled).toBe(true))
    expect(requests).toEqual(['Audio'])
    expect(result.current.result?.content[0]?.id).toBe('Audio')

    rerender({ search: 'Books' })
    expect(result.current.settled).toBe(false)
    expect(result.current.result?.content[0]?.id).toBe('Audio')
    await waitFor(() => expect(result.current.loading).toBe(true))
    await waitFor(() => expect(finishSecond).toBeDefined())
    finishSecond()
    await waitFor(() =>
      expect(result.current.result?.content[0]?.id).toBe('Books'),
    )
    expect(result.current.settled).toBe(true)
  })

  it('reports search failures and clears feedback when input is cleared', async () => {
    server.use(
      http.get('*/api/ecommerce/admin/categories/parent-candidates', () =>
        HttpResponse.json({ code: 'UNAVAILABLE' }, { status: 503 }),
      ),
    )
    const { result, rerender } = renderHook(
      ({ search }) =>
        useCategoryParentSearch(search, undefined, Boolean(search)),
      { initialProps: { search: 'Audio' }, wrapper: TestQueryProvider },
    )
    await waitFor(() => expect(result.current.failed).toBe('audio'))
    expect(result.current.settled).toBe(true)
    expect(result.current.loading).toBe(false)
    rerender({ search: '' })
    expect(result.current.failed).toBeUndefined()
    expect(result.current.result).toBeUndefined()
    expect(result.current.loading).toBe(false)
  })
})

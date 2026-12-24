import { productListParams, validateProductSearch } from './productSearch'
import { expect, it } from 'vitest'

it('validates URL state and keeps normalized supplementary text by code point', () => {
  const search = validateProductSearch({
    page: '-1',
    size: '101',
    q: '  e\u0302\u0301 😀  ',
    slug: 'Bad Slug',
    sortBy: 'unknown',
    sortDirection: 'sideways',
  })

  expect(search).toEqual({
    page: 0,
    size: 20,
    q: 'ế 😀',
    sortBy: 'createdAt',
    sortDirection: 'desc',
  })
  expect(
    productListParams(validateProductSearch({ ...search, slug: 'exact-slug' })),
  ).toMatchObject({
    q: 'ế 😀',
    slug: 'exact-slug',
    page: 0,
    size: 20,
  })
})

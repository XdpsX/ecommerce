import { brandListParams, validateBrandSearch } from './brandSearch'
import { describe, expect, it } from 'vitest'

describe('Brand URL search', () => {
  it('defaults invalid values and limits page size', () => {
    expect(
      validateBrandSearch({
        page: '-2',
        size: '101',
        sortBy: 'invalid',
        sortDirection: 'sideways',
      }),
    ).toEqual({ page: 0, size: 20, sortBy: 'createdAt', sortDirection: 'desc' })
  })

  it('retains supported filters and trims only the API query', () => {
    const search = validateBrandSearch({
      page: '3',
      size: '50',
      q: '  Acme  ',
      status: 'ACTIVE',
      visibility: 'PUBLIC',
      sortBy: 'updatedAt',
      sortDirection: 'asc',
    })
    expect(search).toMatchObject({
      page: 3,
      size: 50,
      q: '  Acme  ',
      status: 'ACTIVE',
      visibility: 'PUBLIC',
    })
    expect(brandListParams(search)).toMatchObject({
      q: 'Acme',
      sortBy: 'updatedAt',
      sortDirection: 'asc',
    })
  })

  it('drops invalid and overlong search input', () => {
    expect(
      validateBrandSearch({
        q: 'x'.repeat(201),
        status: 'unknown',
        visibility: 'ALL',
      }),
    ).toEqual({ page: 0, size: 20, sortBy: 'createdAt', sortDirection: 'desc' })
  })
})

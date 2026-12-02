import {
  validateVariantOptionSearch,
  variantOptionListParams,
} from './variantOptionSearch'
import { describe, expect, it } from 'vitest'

describe('variant option search', () => {
  it('validates URL bounds and uses name ascending defaults', () => {
    expect(
      validateVariantOptionSearch({ page: '-1', size: '101' }),
    ).toMatchObject({
      page: 0,
      size: 20,
      sortBy: 'name',
      sortDirection: 'asc',
    })
    expect(
      validateVariantOptionSearch({
        page: '2',
        size: '50',
        q: 'size',
        status: 'ACTIVE',
        sortBy: 'code',
        sortDirection: 'desc',
      }),
    ).toEqual({
      page: 2,
      size: 50,
      q: 'size',
      status: 'ACTIVE',
      sortBy: 'code',
      sortDirection: 'desc',
    })
  })

  it('sends only applied, trimmed filters to the server', () => {
    const search = validateVariantOptionSearch({ q: ' size ', page: 0 })
    expect(variantOptionListParams(search)).toEqual({
      page: 0,
      size: 20,
      q: 'size',
      sortBy: 'name',
      sortDirection: 'asc',
    })
  })

  it('rejects an overlong query from the URL', () => {
    expect(
      validateVariantOptionSearch({ q: 'x'.repeat(201) }).q,
    ).toBeUndefined()
  })
})

import { isCompleteVariantValueOrder } from './variantValueOrder'
import { describe, expect, it } from 'vitest'

const values = [{ id: 'a' }, { id: 'b' }] as Parameters<
  typeof isCompleteVariantValueOrder
>[1]

describe('variant value order', () => {
  it('requires every value exactly once', () => {
    expect(isCompleteVariantValueOrder(['b', 'a'], values)).toBe(true)
    expect(isCompleteVariantValueOrder(['a'], values)).toBe(false)
    expect(isCompleteVariantValueOrder(['a', 'a'], values)).toBe(false)
    expect(isCompleteVariantValueOrder(['a', 'c'], values)).toBe(false)
  })
})

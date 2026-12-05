import {
  changeShopName,
  changeShopSlug,
  initialShopDraft,
  regenerateShopSlug,
  suggestShopSlug,
  validShopSlug,
} from './shopDraft'
import { describe, expect, it } from 'vitest'

describe('shop slug suggestion', () => {
  it('transliterates Vietnamese and derives a bounded editable slug', () => {
    expect(suggestShopSlug('Cửa hàng Đặng')).toBe('cua-hang-dang')
    expect(suggestShopSlug(`A${'b'.repeat(100)}`)).toHaveLength(100)
  })

  it('keeps suggestions synced until any manual edit, including clearing', () => {
    const first = changeShopName(initialShopDraft(), 'Cửa hàng')
    expect(first.slug).toBe('cua-hang')
    const edited = changeShopSlug(first, '')
    expect(changeShopName(edited, 'Cửa hàng mới').slug).toBe('')
    expect(regenerateShopSlug(edited).slug).toBe('cua-hang')
  })

  it('requires manual entry when no ASCII slug can be derived', () => {
    expect(suggestShopSlug('東京')).toBe('')
    expect(validShopSlug('a'.repeat(100))).toBe(true)
    expect(validShopSlug('a'.repeat(101))).toBe(false)
    expect(validShopSlug('-slug')).toBe(false)
  })
})

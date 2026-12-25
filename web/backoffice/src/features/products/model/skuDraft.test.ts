import {
  buildSkuMatrix,
  normalizeBarcode,
  normalizeSkuCode,
  skuCombinationKey,
  skuMatrixCount,
} from './skuDraft'
import {
  effectiveSkuPrice,
  formatVnd,
  isSkuAmount,
  validSaleTuple,
} from './skuPrice'
import { describe, expect, it } from 'vitest'

describe('SKU draft values', () => {
  it('normalizes code and barcode while preserving barcode zeroes', () => {
    expect(normalizeSkuCode('  a-b_2 ')).toBe('A-B_2')
    expect(normalizeBarcode(' 00012 ')).toBe('00012')
    expect(normalizeBarcode('  ')).toBeNull()
  })

  it('builds a stable combination and bounds explicit matrix counts', () => {
    expect(skuCombinationKey({ z: '2', a: '1' })).toBe('a=1;z=2')
    expect(skuMatrixCount([2, 3, 4])).toBe(24)
    expect(
      buildSkuMatrix({ color: ['red', 'blue'], size: ['s', 'm'] }).combinations,
    ).toHaveLength(4)
    expect(
      buildSkuMatrix({
        color: ['red'],
        size: Array.from({ length: 101 }, (_, index) => String(index)),
      }),
    ).toEqual({ total: 101, combinations: [] })
  })
})

describe('exact VND price values', () => {
  it('accepts zero and the maximum without accepting fraction or overflow', () => {
    expect(isSkuAmount('0')).toBe(true)
    expect(isSkuAmount('999999999999')).toBe(true)
    expect(isSkuAmount('9999999999999')).toBe(false)
    expect(isSkuAmount('1.5')).toBe(false)
  })

  it('validates a full schedule and honors start inclusive, end exclusive', () => {
    expect(
      validSaleTuple(
        '100',
        '0',
        '2026-01-01T00:00:00+07:00',
        '2026-01-02T00:00:00+07:00',
      ),
    ).toBe(true)
    expect(
      validSaleTuple(
        '100',
        '100',
        '2026-01-01T00:00:00Z',
        '2026-01-02T00:00:00Z',
      ),
    ).toBe(false)
    expect(validSaleTuple('100', '', '2026-01-01T00:00:00Z', '')).toBe(false)
    expect(
      effectiveSkuPrice(
        '100',
        '50',
        '2026-01-01T00:00:00Z',
        '2026-01-02T00:00:00Z',
        '2026-01-01T00:00:00Z',
      ),
    ).toBe('50')
    expect(
      effectiveSkuPrice(
        '100',
        '50',
        '2026-01-01T00:00:00Z',
        '2026-01-02T00:00:00Z',
        '2026-01-02T00:00:00Z',
      ),
    ).toBe('100')
    expect(formatVnd('999999999999', 'en-US')).toBe('999,999,999,999 VND')
  })
})

import {
  createOptionBody,
  initialOptionDraft,
  initialValueDraft,
  isValidName,
  updateOptionBody,
  validVariantCode,
} from './variantOptionDraft'
import { describe, expect, it } from 'vitest'

describe('variant option drafts', () => {
  it('defaults new options and values to inactive', () => {
    expect(initialOptionDraft()).toEqual({ name: '', status: 'INACTIVE' })
    expect(initialValueDraft()).toEqual({
      name: '',
      code: '',
      status: 'INACTIVE',
    })
  })

  it('normalizes names by Unicode code point and validates canonical codes', () => {
    expect(isValidName('  e\u0301  ')).toBe(true)
    expect(isValidName('😀'.repeat(100))).toBe(true)
    expect(isValidName('😀'.repeat(101))).toBe(false)
    expect(validVariantCode('size_2')).toBe(true)
    expect(validVariantCode('Size')).toBe(false)
    expect(validVariantCode('size__2')).toBe(false)
    expect(validVariantCode('a'.repeat(65))).toBe(false)
  })

  it('omits a blank create code and never submits code on update', () => {
    expect(createOptionBody({ name: ' Size ', status: 'ACTIVE' }, '')).toEqual({
      name: 'Size',
      status: 'ACTIVE',
    })
    expect(updateOptionBody({ name: 'Size', status: 'ACTIVE' }, 0)).toEqual({
      name: 'Size',
      status: 'ACTIVE',
      expectedVersion: 0,
    })
    expect(
      createOptionBody({ name: 'Size', status: 'ACTIVE' }, '   ').code,
    ).toBe('   ')
  })
})

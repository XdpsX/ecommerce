import {
  createProductBody,
  normalizeProductDraft,
  validateProductDraft,
} from './productDraft'
import { codePointLength } from '@/shared/lib/unicode'
import { expect, it } from 'vitest'

const validDraft = {
  name: '  Cafe\u0301 \u{1f600}  ',
  slug: 'cafe-slug',
  description: '  Text\nline  ',
  categoryId: '11111111-1111-4111-8111-111111111111',
  brandId: '',
}

it('normalizes before counting and maps blank description and Brand to null', () => {
  expect(normalizeProductDraft(validDraft)).toMatchObject({
    name: 'Caf\u00e9 \u{1f600}',
    description: 'Text\nline',
  })
  expect(codePointLength('\u{1f600}')).toBe(1)
  expect(
    createProductBody({ ...validDraft, description: ' \n ', brandId: '' }),
  ).toMatchObject({ description: null, brandId: null })
  expect(validateProductDraft(validDraft)).toEqual({})
})

it('rejects NUL and unpaired UTF-16 surrogates at ingress', () => {
  expect(validateProductDraft({ ...validDraft, name: 'name\u0000' }).name).toBe(
    'nameLength',
  )
  expect(validateProductDraft({ ...validDraft, name: '\ud800' }).name).toBe(
    'nameLength',
  )
  expect(
    validateProductDraft({ ...validDraft, description: '\udc00' }).description,
  ).toBe('descriptionLength')
})

it('counts code points for the description limit', () => {
  expect(
    validateProductDraft({
      ...validDraft,
      description: '\u{1f600}'.repeat(4000),
    }),
  ).toEqual({})
  expect(
    validateProductDraft({
      ...validDraft,
      description: '\u{1f600}'.repeat(4001),
    }).description,
  ).toBe('descriptionLength')
})

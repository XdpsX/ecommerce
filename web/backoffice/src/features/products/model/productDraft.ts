import { normalizeProductText, validProductUnicode } from './productSearch'
import type {
  ProductCreateRequest,
  ProductUpdateRequest,
  ProductView,
} from '@/shared/api/generated/model'
import { codePointLength } from '@/shared/lib/unicode'

export type ProductDraft = {
  name: string
  slug: string
  description: string
  categoryId: string
  brandId: string
}

export type ProductField = keyof ProductDraft
export type ProductDraftErrors = Partial<Record<ProductField, string>>

export function productDraftOf(product?: ProductView): ProductDraft {
  return {
    name: product?.name ?? '',
    slug: product?.slug ?? '',
    description: product?.description ?? '',
    categoryId: product?.category.id ?? '',
    brandId: product?.brand?.id ?? '',
  }
}

export function normalizeProductDraft(draft: ProductDraft): ProductDraft {
  return {
    name: normalizeProductText(draft.name),
    slug: normalizeProductText(draft.slug),
    description: normalizeProductText(draft.description),
    categoryId: draft.categoryId,
    brandId: draft.brandId,
  }
}

export function validateProductDraft(draft: ProductDraft): ProductDraftErrors {
  const errors: ProductDraftErrors = {}
  const normalized = normalizeProductDraft(draft)
  if (
    !validProductUnicode(draft.name) ||
    codePointLength(normalized.name) < 1 ||
    codePointLength(normalized.name) > 200
  )
    errors.name = 'nameLength'
  if (
    !validProductUnicode(draft.slug) ||
    !/^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(normalized.slug) ||
    codePointLength(normalized.slug) > 200
  )
    errors.slug = 'slugInvalid'
  if (
    !validProductUnicode(draft.description) ||
    codePointLength(normalized.description) > 4000
  )
    errors.description = 'descriptionLength'
  if (!normalized.categoryId) errors.categoryId = 'categoryRequired'

  return errors
}

export function createProductBody(draft: ProductDraft): ProductCreateRequest {
  const normalized = normalizeProductDraft(draft)

  return {
    name: normalized.name,
    slug: normalized.slug,
    description: normalized.description || null,
    categoryId: normalized.categoryId,
    brandId: normalized.brandId || null,
  }
}

export function updateProductBody(
  draft: ProductDraft,
  expectedVersion: number,
): ProductUpdateRequest {
  return { ...createProductBody(draft), expectedVersion }
}

export function sameProductDraft(left: ProductDraft, right: ProductDraft) {
  const a = normalizeProductDraft(left)
  const b = normalizeProductDraft(right)

  return (
    a.name === b.name &&
    a.slug === b.slug &&
    a.description === b.description &&
    a.categoryId === b.categoryId &&
    a.brandId === b.brandId
  )
}

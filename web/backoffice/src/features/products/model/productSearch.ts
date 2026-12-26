import type { ListProductsParams } from '@/shared/api/generated/model'
import {
  codePointLength,
  trimAndNormalizeNfc as normalizeProductText,
  validDatabaseText as validProductUnicode,
} from '@/shared/lib/unicode'

export type ProductSearch = ListProductsParams & {
  page: number
  size: number
  sortBy: 'name' | 'createdAt' | 'updatedAt'
  sortDirection: 'asc' | 'desc'
}

export { normalizeProductText, validProductUnicode }

function optionalText(value: unknown, maxLength: number) {
  if (typeof value !== 'string' || !validProductUnicode(value)) return undefined
  const canonical = normalizeProductText(value)

  return canonical && codePointLength(canonical) <= maxLength
    ? canonical
    : undefined
}

export function validateProductSearch(
  value: Record<string, unknown>,
): ProductSearch {
  const page = Number(value.page)
  const size = Number(value.size)
  const q = optionalText(value.q, 200)
  const slug = optionalText(value.slug, 200)

  return {
    page: Number.isInteger(page) && page >= 0 ? page : 0,
    size: Number.isInteger(size) && size >= 1 && size <= 100 ? size : 20,
    ...(q ? { q } : {}),
    ...(slug && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(slug) ? { slug } : {}),
    ...(typeof value.categoryId === 'string' &&
    /^[0-9a-f-]{36}$/i.test(value.categoryId)
      ? { categoryId: value.categoryId }
      : {}),
    ...(typeof value.brandId === 'string' &&
    /^[0-9a-f-]{36}$/i.test(value.brandId)
      ? { brandId: value.brandId }
      : {}),
    sortBy:
      value.sortBy === 'name' || value.sortBy === 'updatedAt'
        ? value.sortBy
        : 'createdAt',
    sortDirection: value.sortDirection === 'asc' ? 'asc' : 'desc',
  }
}

export function productListParams(search: ProductSearch): ListProductsParams {
  const { page, size, q, slug, categoryId, brandId, sortBy, sortDirection } =
    search

  return {
    page,
    size,
    ...(q ? { q } : {}),
    ...(slug ? { slug } : {}),
    ...(categoryId ? { categoryId } : {}),
    ...(brandId ? { brandId } : {}),
    sortBy,
    sortDirection,
  }
}

import type { ListVariantOptionsParams } from '@/shared/api/generated/model'

export type VariantOptionSearch = ListVariantOptionsParams & {
  page: number
  size: number
  sortBy: 'code' | 'name' | 'createdAt' | 'updatedAt'
  sortDirection: 'asc' | 'desc'
}

export function validateVariantOptionSearch(
  value: Record<string, unknown>,
): VariantOptionSearch {
  const page = Number(value.page)
  const size = Number(value.size)

  return {
    page: Number.isInteger(page) && page >= 0 ? page : 0,
    size: Number.isInteger(size) && size >= 1 && size <= 100 ? size : 20,
    ...(typeof value.q === 'string' && value.q.length <= 200 && value.q
      ? { q: value.q }
      : {}),
    ...(value.status === 'ACTIVE' || value.status === 'INACTIVE'
      ? { status: value.status }
      : {}),
    sortBy:
      value.sortBy === 'code' ||
      value.sortBy === 'name' ||
      value.sortBy === 'updatedAt'
        ? value.sortBy
        : value.sortBy === 'createdAt'
          ? value.sortBy
          : 'name',
    sortDirection: value.sortDirection === 'desc' ? 'desc' : 'asc',
  }
}

export function variantOptionListParams(
  search: VariantOptionSearch,
): ListVariantOptionsParams {
  return {
    page: search.page,
    size: search.size,
    ...(search.q?.trim() ? { q: search.q.trim() } : {}),
    ...(search.status ? { status: search.status } : {}),
    sortBy: search.sortBy,
    sortDirection: search.sortDirection,
  }
}

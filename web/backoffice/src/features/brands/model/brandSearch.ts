import type { ListBrandsParams } from '@/shared/api/generated/model'

export type BrandSearch = ListBrandsParams & {
  page: number
  size: number
  sortBy: 'createdAt' | 'updatedAt' | 'name'
  sortDirection: 'asc' | 'desc'
}

export function validateBrandSearch(
  value: Record<string, unknown>,
): BrandSearch {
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
    ...(value.visibility === 'PUBLIC' || value.visibility === 'PRIVATE'
      ? { visibility: value.visibility }
      : {}),
    sortBy:
      value.sortBy === 'name' || value.sortBy === 'updatedAt'
        ? value.sortBy
        : 'createdAt',
    sortDirection: value.sortDirection === 'asc' ? 'asc' : 'desc',
  }
}

export function brandListParams(search: BrandSearch): ListBrandsParams {
  const { page, size, q, status, visibility, sortBy, sortDirection } = search

  return {
    page,
    size,
    ...(q?.trim() ? { q: q.trim() } : {}),
    ...(status ? { status } : {}),
    ...(visibility ? { visibility } : {}),
    sortBy,
    sortDirection,
  }
}

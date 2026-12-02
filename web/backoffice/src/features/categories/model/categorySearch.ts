import type { ListCategoriesParams } from '@/shared/api/generated/model'

const uuidPattern =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i

export type CategorySearch = ListCategoriesParams

export function validateCategorySearch(
  value: Record<string, unknown>,
): CategorySearch {
  const page = Number(value.page)
  const size = Number(value.size)
  const status =
    value.status === 'ACTIVE' || value.status === 'INACTIVE'
      ? value.status
      : undefined
  const visibility =
    value.visibility === 'PUBLIC' || value.visibility === 'PRIVATE'
      ? value.visibility
      : undefined
  const parentId =
    typeof value.parentId === 'string' && uuidPattern.test(value.parentId)
      ? value.parentId
      : undefined
  const rootId =
    typeof value.rootId === 'string' && uuidPattern.test(value.rootId)
      ? value.rootId
      : undefined
  const sortBy =
    value.sortBy === 'updatedAt' || value.sortBy === 'name'
      ? value.sortBy
      : 'createdAt'
  const sortDirection = value.sortDirection === 'asc' ? 'asc' : 'desc'

  const q =
    typeof value.q === 'string' && value.q.length <= 200 ? value.q : undefined
  const rootsOnly = value.rootsOnly === true || value.rootsOnly === 'true'

  return {
    page: Number.isInteger(page) && page >= 0 ? page : 0,
    size: Number.isInteger(size) && size >= 1 && size <= 100 ? size : 20,
    ...(q ? { q } : {}),
    ...(status ? { status } : {}),
    ...(visibility ? { visibility } : {}),
    ...(parentId ? { parentId } : {}),
    ...(rootsOnly ? { rootsOnly: true } : {}),
    ...(rootId ? { rootId } : {}),
    sortBy,
    sortDirection,
  }
}

export function categoryListParams(
  search: CategorySearch,
): ListCategoriesParams {
  const {
    page,
    size,
    q,
    status,
    visibility,
    parentId,
    rootsOnly,
    rootId,
    sortBy,
    sortDirection,
  } = search

  return {
    ...(page !== undefined ? { page } : {}),
    ...(size !== undefined ? { size } : {}),
    ...(q?.trim() ? { q: q.trim() } : {}),
    ...(status ? { status } : {}),
    ...(visibility ? { visibility } : {}),
    ...(parentId ? { parentId } : {}),
    ...(rootsOnly ? { rootsOnly: true } : {}),
    ...(rootId ? { rootId } : {}),
    ...(sortBy ? { sortBy } : {}),
    ...(sortDirection ? { sortDirection } : {}),
  }
}

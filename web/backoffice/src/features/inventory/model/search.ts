import type { ListInventoryParams } from '@/shared/api/generated/model'
import {
  codePointLength,
  trimAndNormalizeNfc,
  validDatabaseText,
} from '@/shared/lib/unicode'

export const uuidPattern =
  '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'
export const uuid = new RegExp('^' + uuidPattern + '$')
type InventorySearch = ListInventoryParams &
  Required<
    Pick<ListInventoryParams, 'page' | 'size' | 'sortBy' | 'sortDirection'>
  >

function pageIndex(value: unknown) {
  const page = Number(value)

  return Number.isInteger(page) && page >= 0 && page <= 2147483647 ? page : 0
}

export function validateInventorySearch(
  value: Record<string, unknown>,
): InventorySearch {
  const q =
    typeof value.q === 'string' && validDatabaseText(value.q)
      ? trimAndNormalizeNfc(value.q)
      : ''
  const size = Number(value.size)
  const { productId, skuStatus, stockState, sortBy, sortDirection } = value

  return {
    page: pageIndex(value.page),
    size: Number.isInteger(size) && size > 0 && size <= 100 ? size : 20,
    ...(q && codePointLength(q) <= 200 ? { q } : {}),
    ...(typeof productId === 'string' && uuid.test(productId)
      ? { productId }
      : {}),
    ...(skuStatus === 'ACTIVE' || skuStatus === 'INACTIVE'
      ? { skuStatus }
      : {}),
    ...(stockState === 'IN_STOCK' || stockState === 'OUT_OF_STOCK'
      ? { stockState }
      : {}),
    sortBy: sortBy === 'onHand' || sortBy === 'updatedAt' ? sortBy : 'skuCode',
    sortDirection: sortDirection === 'desc' ? 'desc' : 'asc',
  }
}
export function validateInventoryDetailSearch(value: Record<string, unknown>) {
  return {
    ...validateInventorySearch(value),
    historyPage: pageIndex(value.historyPage),
  }
}

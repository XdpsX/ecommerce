import {
  AfterSalesKind,
  AfterSalesState,
  type ListAfterSalesParams,
} from '@/shared/api/generated/model'
import { uuid } from '@/shared/lib/uuid'

type Filters = ListAfterSalesParams &
  Required<Pick<ListAfterSalesParams, 'page' | 'size' | 'sort' | 'direction'>>
function instant(value: unknown) {
  if (
    typeof value === 'string' &&
    /^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d{1,3})?)?Z$/.test(value) &&
    Number.isFinite(Date.parse(value))
  )
    return new Date(value).toISOString()
}
export function validateAfterSalesSearch(
  value: Record<string, unknown>,
): Filters {
  const { orderId, caseId } = value
  const state = Object.values(AfterSalesState).find((v) => v === value.state)
  const kind = Object.values(AfterSalesKind).find((v) => v === value.kind)
  const page = Number(value.page),
    size = Number(value.size)
  const createdFrom = instant(value.createdFrom),
    createdBefore = instant(value.createdBefore)

  return {
    page:
      Number.isInteger(page) &&
      page >= 0 &&
      page * (Number.isInteger(size) && size > 0 && size <= 100 ? size : 20) <=
        2147483647
        ? page
        : 0,
    size: Number.isInteger(size) && size > 0 && size <= 100 ? size : 20,
    sort: value.sort === 'updatedAt' ? 'updatedAt' : 'createdAt',
    direction: value.direction === 'asc' ? 'asc' : 'desc',
    ...(typeof orderId === 'string' && uuid.test(orderId) ? { orderId } : {}),
    ...(typeof caseId === 'string' && uuid.test(caseId) ? { caseId } : {}),
    ...(state ? { state } : {}),
    ...(kind ? { kind } : {}),
    ...(createdFrom ? { createdFrom } : {}),
    ...(createdBefore && (!createdFrom || createdBefore > createdFrom)
      ? { createdBefore }
      : {}),
  }
}

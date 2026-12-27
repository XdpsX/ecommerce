import {
  type ListOrdersParams,
  OrderStatus,
  PaymentStatus,
} from '@/shared/api/generated/model'
import { uuid } from '@/shared/lib/uuid'

type Filters = ListOrdersParams &
  Required<Pick<ListOrdersParams, 'page' | 'size' | 'sort' | 'direction'>>
function instant(value: unknown) {
  if (
    typeof value === 'string' &&
    /^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d{1,3})?)?Z$/.test(value) &&
    Number.isFinite(Date.parse(value))
  )
    return new Date(value).toISOString()
}
export function validateOrderSearch(value: Record<string, unknown>): Filters {
  const { orderId } = value
  const status = Object.values(OrderStatus).find((v) => v === value.status)
  const paymentStatus = Object.values(PaymentStatus).find(
    (v) => v === value.paymentStatus,
  )
  const page = Number(value.page),
    size = Number(value.size)
  const createdFrom = instant(value.createdFrom),
    createdBefore = instant(value.createdBefore)

  return {
    page: Number.isInteger(page) && page >= 0 && page <= 2147483647 ? page : 0,
    size: Number.isInteger(size) && size > 0 && size <= 100 ? size : 20,
    sort: value.sort === 'total' ? 'total' : 'createdAt',
    direction: value.direction === 'asc' ? 'asc' : 'desc',
    ...(typeof orderId === 'string' && uuid.test(orderId) ? { orderId } : {}),
    ...(status ? { status } : {}),
    ...(paymentStatus ? { paymentStatus } : {}),
    ...(createdFrom ? { createdFrom } : {}),
    ...(createdBefore && (!createdFrom || createdBefore > createdFrom)
      ? { createdBefore }
      : {}),
  }
}

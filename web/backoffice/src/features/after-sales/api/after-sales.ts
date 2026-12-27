import { invalidateInventory } from '@/features/inventory/api/inventory'
import { invalidateOrders } from '@/features/orders/api/orders'
import {
  getAfterSales,
  getAfterSalesContext,
  listAfterSales,
} from '@/shared/api/generated/backoffice'
import type { ListAfterSalesParams } from '@/shared/api/generated/model'
import { type QueryClient, queryOptions } from '@tanstack/react-query'

export type Scope = {
  shopId: string
  read: boolean
  write: boolean
  orderRead: boolean
  inventoryRead: boolean
  subject: string | undefined
  generation: number
}
export function afterSales(scope: Scope) {
  const { generation, subject, shopId, read } = scope
  const root = ['after-sales', generation, subject, shopId] as const

  return {
    list: (search: ListAfterSalesParams) =>
      queryOptions({
        queryKey: [...root, 'list', search],
        enabled: read,
        retry: false,
        queryFn: ({ signal }) =>
          listAfterSales(shopId, search, undefined, signal),
      }),
    detail: (id: string) =>
      queryOptions({
        queryKey: [...root, 'detail', id],
        enabled: read,
        retry: false,
        queryFn: ({ signal }) => getAfterSales(shopId, id, undefined, signal),
      }),
    context: (order: string) =>
      queryOptions({
        queryKey: [...root, 'context', order],
        enabled: read && !!order,
        retry: false,
        queryFn: ({ signal }) =>
          getAfterSalesContext(shopId, order, undefined, signal),
      }),
    refresh: (client: QueryClient, stock: boolean) => {
      if (read) void client.invalidateQueries({ queryKey: root })
      if (scope.orderRead)
        void invalidateOrders(client, generation, subject, shopId)
      if (stock && scope.inventoryRead)
        void invalidateInventory(client, generation, subject, shopId)
    },
  }
}

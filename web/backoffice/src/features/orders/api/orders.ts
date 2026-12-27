import { getOrder, listOrders } from '@/shared/api/generated/backoffice'
import type { ListOrdersParams } from '@/shared/api/generated/model'
import { type QueryClient, queryOptions } from '@tanstack/react-query'

export function orderQueries(
  generation: number,
  subject: string | undefined,
  shopId: string,
) {
  const root = ['orders', generation, subject, shopId] as const

  return {
    root,
    list: (search: ListOrdersParams) =>
      queryOptions({
        queryKey: [...root, 'list', search],
        queryFn: ({ signal }) => listOrders(shopId, search, undefined, signal),
        retry: false,
      }),
    detail: (orderId: string, entry: string) =>
      queryOptions({
        queryKey: [...root, 'detail', orderId, entry],
        queryFn: ({ signal }) => getOrder(shopId, orderId, undefined, signal),
        retry: false,
      }),
  }
}

export function invalidateOrders(
  client: QueryClient,
  generation: number,
  subject: string | undefined,
  shopId: string,
) {
  return client.invalidateQueries({
    queryKey: orderQueries(generation, subject, shopId).root,
  })
}

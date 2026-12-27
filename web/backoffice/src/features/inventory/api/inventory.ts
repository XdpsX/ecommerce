import {
  getInventoryAdjustment as fetchReceipt,
  getInventoryItem as fetchItem,
  listInventory,
  listInventoryActivity,
} from '@/shared/api/generated/backoffice'
import type { ListInventoryParams } from '@/shared/api/generated/model'
import { type QueryClient, queryOptions } from '@tanstack/react-query'

export { adjustInventory } from '@/shared/api/generated/backoffice'

export function getInventoryItem(
  shopId: string,
  skuId: string,
  signal?: AbortSignal,
) {
  return fetchItem(shopId, skuId, undefined, signal)
}

export function getInventoryAdjustment(
  shopId: string,
  adjustmentId: string,
  signal?: AbortSignal,
) {
  return fetchReceipt(shopId, adjustmentId, undefined, signal)
}

export function inventoryQueries(
  generation: number,
  subject: string | undefined,
  shopId: string,
) {
  const root = ['inventory', generation, subject, shopId] as const

  return {
    root,
    list: (params: ListInventoryParams) =>
      queryOptions({
        queryKey: [...root, 'list', params],
        queryFn: ({ signal }) =>
          listInventory(shopId, params, undefined, signal),
        retry: false,
      }),
    item: (skuId: string, entry: string) =>
      queryOptions({
        queryKey: [...root, 'detail', skuId, entry],
        queryFn: ({ signal }) => getInventoryItem(shopId, skuId, signal),
        retry: false,
      }),
    history: (skuId: string, entry: string, page: number) =>
      queryOptions({
        queryKey: [...root, 'history', skuId, entry, page],
        queryFn: ({ signal }) =>
          listInventoryActivity(
            shopId,
            skuId,
            { page, size: 20 },
            undefined,
            signal,
          ),
        retry: false,
      }),
  }
}

export function invalidateInventory(
  client: QueryClient,
  generation: number,
  subject: string | undefined,
  shopId: string,
) {
  return client.invalidateQueries({
    queryKey: inventoryQueries(generation, subject, shopId).root,
  })
}

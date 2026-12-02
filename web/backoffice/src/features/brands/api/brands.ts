import {
  createBrand,
  deleteBrand,
  getBrand,
  listBrands,
  suggestBrandSlug,
  updateBrand,
} from '@/shared/api/generated/backoffice'
import type {
  ListBrandsParams,
  UpdateBrand,
} from '@/shared/api/generated/model'
import { type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

export const brandKeys = {
  all: ['brands'] as const,
  list: (params: ListBrandsParams) => ['brands', 'list', params] as const,
  detail: (id: string) => ['brands', 'detail', id] as const,
}

export function brandListOptions(params: ListBrandsParams) {
  return queryOptions({
    queryKey: brandKeys.list(params),
    queryFn: ({ signal }) => listBrands(params, undefined, signal),
  })
}
export function brandDetailOptions(id: string) {
  return queryOptions({
    queryKey: brandKeys.detail(id),
    queryFn: ({ signal }) => getBrand(id, undefined, signal),
  })
}
export function useBrandList(params: ListBrandsParams) {
  return useQuery(brandListOptions(params))
}
export function useBrand(id: string, enabled = true) {
  return useQuery({ ...brandDetailOptions(id), enabled })
}
export const brandApi = {
  create: createBrand,
  update: (id: string, body: UpdateBrand) => updateBrand(id, body),
  delete: deleteBrand,
  get: getBrand,
  list: listBrands,
  suggest: (name: string, signal?: AbortSignal) =>
    suggestBrandSlug({ name }, undefined, signal),
}
export async function invalidateBrands(client: QueryClient, id?: string) {
  await client.invalidateQueries({ queryKey: brandKeys.all })
  if (id) await client.invalidateQueries({ queryKey: brandKeys.detail(id) })
}

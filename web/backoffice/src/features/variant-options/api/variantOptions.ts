import {
  createVariantOption,
  createVariantValue,
  getVariantOption,
  listVariantOptions,
  reorderVariantValues,
  updateVariantOption,
  updateVariantValue,
} from '@/shared/api/generated/backoffice'
import type {
  CreateVariantOption,
  CreateVariantValue,
  ListVariantOptionsParams,
  ReorderVariantValues,
  UpdateVariantOption,
  UpdateVariantValue,
  VariantOption,
} from '@/shared/api/generated/model'
import { type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

export const variantOptionKeys = {
  all: ['variant-options'] as const,
  list: (params: ListVariantOptionsParams) =>
    ['variant-options', 'list', params] as const,
  detail: (id: string) => ['variant-options', 'detail', id] as const,
}

export function variantOptionListOptions(params: ListVariantOptionsParams) {
  return queryOptions({
    queryKey: variantOptionKeys.list(params),
    queryFn: ({ signal }) => listVariantOptions(params, undefined, signal),
  })
}

export function variantOptionDetailOptions(id: string) {
  return queryOptions({
    queryKey: variantOptionKeys.detail(id),
    queryFn: ({ signal }) => getVariantOption(id, undefined, signal),
  })
}

export function useVariantOptionList(params: ListVariantOptionsParams) {
  return useQuery(variantOptionListOptions(params))
}

export function useVariantOption(id: string, enabled = true) {
  return useQuery({ ...variantOptionDetailOptions(id), enabled })
}

export const variantOptionApi = {
  list: listVariantOptions,
  create: (body: CreateVariantOption) => createVariantOption(body),
  update: (id: string, body: UpdateVariantOption) =>
    updateVariantOption(id, body),
  get: getVariantOption,
  addValue: (id: string, body: CreateVariantValue) =>
    createVariantValue(id, body),
  updateValue: (id: string, valueId: string, body: UpdateVariantValue) =>
    updateVariantValue(id, valueId, body),
  reorder: (id: string, body: ReorderVariantValues) =>
    reorderVariantValues(id, body),
}

export async function acceptVariantOption(
  client: QueryClient,
  option: VariantOption,
) {
  client.setQueryData(variantOptionKeys.detail(option.id), option)
  await client.invalidateQueries({ queryKey: variantOptionKeys.all })
}

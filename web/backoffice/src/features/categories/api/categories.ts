import {
  findCategoryParentCandidates,
  getCategoryStructure,
  listCategories,
  saveCategoryStructure as saveCategoryStructureRequest,
} from '@/shared/api/generated/backoffice'
import type {
  FindCategoryParentCandidatesParams,
  ListCategoriesParams,
  StructureBatch,
} from '@/shared/api/generated/model'
import { type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

export type { ParentCandidate } from '@/shared/api/generated/model'

export const categoryKeys = {
  all: ['categories'] as const,
  list: (params: ListCategoriesParams) =>
    ['categories', 'list', params] as const,
  structure: ['categories', 'structure'] as const,
  parentSearch: (query: string, excludeCategoryId?: string) =>
    ['categories', 'parent-search', query, excludeCategoryId] as const,
}

export function categoryListOptions(params: ListCategoriesParams) {
  return queryOptions({
    queryKey: categoryKeys.list(params),
    queryFn: ({ signal }) => listCategories(params, undefined, signal),
  })
}

export function categoryStructureOptions() {
  return queryOptions({
    queryKey: categoryKeys.structure,
    queryFn: ({ signal }) => getCategoryStructure(undefined, signal),
  })
}

export function fetchCategoryParentCandidates(
  query: string,
  excludeCategoryId: string | undefined,
  page: number,
  signal?: AbortSignal,
) {
  const params: FindCategoryParentCandidatesParams = {
    page,
    size: 20,
    q: query,
    ...(excludeCategoryId === undefined ? {} : { excludeCategoryId }),
  }

  return findCategoryParentCandidates(params, undefined, signal)
}

export type StructureBatchRequest = StructureBatch

export function saveCategoryStructure(
  body: StructureBatchRequest,
  signal?: AbortSignal,
) {
  return saveCategoryStructureRequest(body, undefined, signal)
}

export function useCategoryList(params: ListCategoriesParams) {
  return useQuery(categoryListOptions(params))
}

export function useCategoryStructure(enabled = true) {
  return useQuery({ ...categoryStructureOptions(), enabled })
}

export function invalidateCategories(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: categoryKeys.all })
}

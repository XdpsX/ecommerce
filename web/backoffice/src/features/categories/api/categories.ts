import { apiClient } from '@/shared/api/client'
import {
  getCategoryStructure,
  listCategories,
} from '@/shared/api/generated/backoffice'
import type { ListCategoriesParams } from '@/shared/api/generated/model'
import type { Structure } from '@/shared/api/generated/model'
import { type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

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

export type ParentCandidate = {
  id: string
  name: string
  breadcrumb: string[]
  depth: number
  version: number
}

export type ParentCandidatePage = {
  content: ParentCandidate[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export function fetchCategoryParentCandidates(
  query: string,
  excludeCategoryId: string | undefined,
  page: number,
  signal?: AbortSignal,
) {
  return apiClient<ParentCandidatePage>({
    url: '/api/ecommerce/admin/categories/parent-candidates',
    method: 'GET',
    params: { page, size: 20, q: query, excludeCategoryId },
    signal,
  })
}

export type StructureBatchRequest = {
  expectedStructureRevision: number
  projection: 'ALL' | 'EFFECTIVELY_VISIBLE'
  expectedVersions: { categoryId: string; version: number }[]
  moves: {
    categoryId: string
    parentId?: string | null
    beforeId?: string | null
    afterId?: string | null
  }[]
  orders: { parentId?: string | null; orderedIds: string[] }[]
}

export function saveCategoryStructure(
  body: StructureBatchRequest,
  signal?: AbortSignal,
) {
  return apiClient<Structure>({
    url: '/api/ecommerce/admin/categories/structure',
    method: 'PUT',
    data: body,
    signal,
  })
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

import {
  getCategoryStructure,
  listCategories,
} from '@/shared/api/generated/backoffice'
import type { ListCategoriesParams } from '@/shared/api/generated/model'
import { type QueryClient, queryOptions, useQuery } from '@tanstack/react-query'

export const categoryKeys = {
  all: ['categories'] as const,
  list: (params: ListCategoriesParams) =>
    ['categories', 'list', params] as const,
  structure: ['categories', 'structure'] as const,
  parentSearch: (query: string) =>
    ['categories', 'parent-search', query] as const,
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

export function categoryParentSearchOptions(query: string) {
  return queryOptions({
    queryKey: categoryKeys.parentSearch(query),
    queryFn: async ({ signal }) => {
      const result = await listCategories(
        { page: 0, size: 100, q: query },
        undefined,
        signal,
      )

      return {
        query: query.toLocaleLowerCase(),
        ids: new Set(result.content.map((category) => category.id)),
      }
    },
    retry: false,
    refetchOnWindowFocus: false,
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

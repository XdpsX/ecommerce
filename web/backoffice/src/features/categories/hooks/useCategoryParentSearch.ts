import { categoryKeys, fetchCategoryParentCandidates } from '../api/categories'
import { keepPreviousData, useInfiniteQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'

export function useCategoryParentSearch(
  search: string,
  excludeCategoryId?: string,
  enabled = true,
) {
  const [debouncedSearch, setDebouncedSearch] = useState('')
  useEffect(() => {
    const timeout = window.setTimeout(() => setDebouncedSearch(search), 200)

    return () => window.clearTimeout(timeout)
  }, [search])

  const query = debouncedSearch.trim()
  const requestEnabled = enabled && debouncedSearch === search
  const request = useInfiniteQuery({
    queryKey: categoryKeys.parentSearch(query, excludeCategoryId),
    initialPageParam: 0,
    queryFn: ({ signal, pageParam }) =>
      fetchCategoryParentCandidates(
        query,
        excludeCategoryId,
        pageParam,
        signal,
      ),
    getNextPageParam: (lastPage) =>
      lastPage.number + 1 < lastPage.totalPages
        ? lastPage.number + 1
        : undefined,
    enabled: requestEnabled,
    placeholderData: keepPreviousData,
    retry: false,
  })
  const result = request.data
    ? {
        ...request.data.pages[request.data.pages.length - 1]!,
        content: request.data.pages.flatMap((page) => page.content),
      }
    : undefined
  const failed =
    requestEnabled && request.isError ? query.toLocaleLowerCase() : undefined

  return {
    result,
    failed,
    loading: requestEnabled && request.isFetching,
    hasMore: request.hasNextPage,
    loadMore: request.fetchNextPage,
    settled:
      requestEnabled &&
      !request.isPlaceholderData &&
      (request.isSuccess || request.isError),
  }
}

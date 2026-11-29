import { categoryParentSearchOptions } from '../api/categories'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'

export function useCategoryParentSearch(search: string) {
  const [debouncedSearch, setDebouncedSearch] = useState('')
  useEffect(() => {
    const timeout = window.setTimeout(() => setDebouncedSearch(search), 200)

    return () => window.clearTimeout(timeout)
  }, [search])

  const query = debouncedSearch.trim()
  const enabled = debouncedSearch === search && Boolean(query)
  const request = useQuery({
    ...categoryParentSearchOptions(query),
    enabled,
    placeholderData: keepPreviousData,
  })
  const result = search.trim() ? request.data : undefined
  const failed =
    enabled && request.isError ? query.toLocaleLowerCase() : undefined

  return {
    result,
    failed,
    loading: enabled && request.isFetching,
    settled:
      enabled &&
      !request.isPlaceholderData &&
      (request.isSuccess || request.isError),
  }
}

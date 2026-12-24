import { brandFilterOptions, categoryFilterOptions } from '../api/products'
import { normalizeProductText } from '../model/productSearch'
import { useSession } from '@/features/auth/session'
import { getSessionGeneration } from '@/shared/api/client'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import { useQuery } from '@tanstack/react-query'
import { useParams } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

type CatalogFilterFieldProps = {
  kind: 'category' | 'brand'
  value?: string | undefined
  label: string
  selectedLabel?: string | undefined
  canLookup: boolean
  onChange: (value?: string) => void
}

export function CatalogFilterField({
  kind,
  value,
  label,
  selectedLabel,
  canLookup,
  onChange,
}: CatalogFilterFieldProps) {
  const { shopId } = useParams({ from: '/shops/$shopId/products' })
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const { t } = useTranslation('products')
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const params = {
    page,
    size: 20,
    ...(normalizeProductText(query) ? { q: normalizeProductText(query) } : {}),
  }
  const categories = useQuery({
    ...categoryFilterOptions(generation, subject, shopId, params),
    enabled: Boolean(canLookup && kind === 'category' && subject),
  })
  const brands = useQuery({
    ...brandFilterOptions(generation, subject, shopId, params),
    enabled: Boolean(canLookup && kind === 'brand' && subject),
  })
  const results =
    kind === 'category'
      ? (categories.data?.content.map((item) => ({
          value: item.id,
          label: item.breadcrumb.join(' / '),
        })) ?? [])
      : (brands.data?.content.map((item) => ({
          value: item.id,
          label: item.name,
        })) ?? [])
  const resultPage = kind === 'category' ? categories.data : brands.data
  const queryState = kind === 'category' ? categories : brands
  const options = [
    { value: '', label: t('filters.any') },
    ...(value && !results.some((item) => item.value === value)
      ? [{ value, label: selectedLabel || value }]
      : []),
    ...results,
  ]

  return (
    <div className="grid min-w-0 gap-1.5 text-[0.8125rem] font-medium">
      <span>{label}</span>
      {canLookup ? (
        <div className="grid min-w-0 gap-1.5">
          <SearchInput
            aria-label={t('filters.lookupSearch', { label })}
            value={query}
            placeholder={t('filters.lookupSearchPlaceholder')}
            onChange={(event) => {
              setQuery(event.currentTarget.value)
              setPage(0)
            }}
          />
          <label className="sr-only" htmlFor={`product-${kind}-filter`}>
            {label}
          </label>
          <SelectField
            id={`product-${kind}-filter`}
            value={value ?? ''}
            options={options}
            onValueChange={(next) => onChange(next || undefined)}
          />
          {queryState.isError && (
            <div className="flex flex-wrap items-center gap-2 text-xs text-destructive">
              <span role="alert">{t('filters.lookupFailed')}</span>
              <Button
                size="sm"
                variant="outline"
                onClick={() => void queryState.refetch()}
              >
                {t('actions.retry')}
              </Button>
            </div>
          )}
          {resultPage && resultPage.totalPages > 1 && (
            <div className="flex items-center justify-between text-xs text-muted-foreground">
              <Button
                size="sm"
                variant="ghost"
                disabled={page === 0 || queryState.isFetching}
                onClick={() => setPage((current) => current - 1)}
              >
                {t('actions.previous')}
              </Button>
              <span>
                {t('filters.page', {
                  page: page + 1,
                  pages: resultPage.totalPages,
                })}
              </span>
              <Button
                size="sm"
                variant="ghost"
                disabled={
                  page + 1 >= resultPage.totalPages || queryState.isFetching
                }
                onClick={() => setPage((current) => current + 1)}
              >
                {t('actions.next')}
              </Button>
            </div>
          )}
        </div>
      ) : (
        <>
          <label className="sr-only" htmlFor={`product-${kind}-filter`}>
            {label}
          </label>
          <SearchInput
            id={`product-${kind}-filter`}
            inputMode="text"
            value={value ?? ''}
            placeholder={t('filters.uuidPlaceholder')}
            onChange={(event) =>
              onChange(event.currentTarget.value || undefined)
            }
          />
          <span className="text-xs font-normal text-muted-foreground">
            {t('filters.lookupUnavailable')}
          </span>
        </>
      )}
    </div>
  )
}

import { brandFilterOptions, categoryFilterOptions } from '../api/products'
import { normalizeProductText } from '../model/productSearch'
import { useSession } from '@/features/auth/session'
import { getSessionGeneration } from '@/shared/api/client'
import type { ProductView } from '@/shared/api/generated/model'
import { SearchInput } from '@/shared/components/forms/SearchInput'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import { limitCodePoints } from '@/shared/lib/unicode'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

type CatalogPickerProps = {
  kind: 'category' | 'brand'
  shopId: string
  value: string
  current?:
    ProductView['category'] | NonNullable<ProductView['brand']> | undefined
  canLookup: boolean
  disabled?: boolean | undefined
  error?: string | undefined
  onChange: (value: string) => void
}

export function CatalogPicker({
  kind,
  shopId,
  value,
  current,
  canLookup,
  disabled = false,
  error,
  onChange,
}: CatalogPickerProps) {
  const { subject } = useSession()
  const { t } = useTranslation('products')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const canonicalQuery = limitCodePoints(normalizeProductText(q), 200)
  const parameters = {
    page,
    size: 20,
    ...(canonicalQuery ? { q: canonicalQuery } : {}),
  }
  const categories = useQuery({
    ...categoryFilterOptions(
      getSessionGeneration(),
      subject,
      shopId,
      parameters,
    ),
    enabled: canLookup && kind === 'category' && Boolean(subject),
  })
  const brands = useQuery({
    ...brandFilterOptions(getSessionGeneration(), subject, shopId, parameters),
    enabled: canLookup && kind === 'brand' && Boolean(subject),
  })
  const items =
    kind === 'category'
      ? (categories.data?.content.map((item) => ({
          value: item.id,
          label: item.breadcrumb.join(' / '),
        })) ?? [])
      : (brands.data?.content.map((item) => ({
          value: item.id,
          label: item.name,
        })) ?? [])
  const result = kind === 'category' ? categories : brands
  const currentLabel = current
    ? kind === 'category' && 'breadcrumb' in current
      ? current.breadcrumb.join(' / ')
      : current.name
    : ''
  const options = [
    ...(kind === 'brand' ? [{ value: '', label: t('values.none') }] : []),
    ...(value && !items.some((item) => item.value === value)
      ? [{ value, label: currentLabel || value }]
      : []),
    ...items,
  ]

  return (
    <div className="grid min-w-0 gap-1.5 text-sm font-medium">
      <label htmlFor={`product-${kind}`}>{t(`fields.${kind}`)}</label>
      {canLookup && (
        <SearchInput
          aria-label={t('editor.searchCatalog', { field: t(`fields.${kind}`) })}
          value={q}
          placeholder={t('editor.searchCatalogPlaceholder')}
          disabled={disabled}
          onChange={(event) => {
            setQ(event.currentTarget.value)
            setPage(0)
          }}
        />
      )}
      <SelectField
        id={`product-${kind}`}
        value={value}
        options={options}
        disabled={disabled || (kind === 'category' && !canLookup)}
        onValueChange={onChange}
      />
      {!canLookup && (
        <span className="text-xs font-normal text-muted-foreground">
          {kind === 'category'
            ? t('editor.categoryLookupUnavailable')
            : t('editor.brandLookupUnavailable')}
        </span>
      )}
      {error && (
        <span role="alert" className="text-sm text-destructive">
          {t(`errors.${error}`)}
        </span>
      )}
      {result.isError && (
        <div className="flex flex-wrap items-center gap-2 text-xs text-destructive">
          <span role="alert">{t('editor.lookupFailed')}</span>
          <Button
            size="sm"
            variant="outline"
            onClick={() => void result.refetch()}
          >
            {t('actions.retry')}
          </Button>
        </div>
      )}
      {canLookup && result.isPending && (
        <span role="status">{t('editor.lookupLoading')}</span>
      )}
      {canLookup && result.data?.content.length === 0 && (
        <span className="text-xs text-muted-foreground">
          {t('editor.noOptions')}
        </span>
      )}
      {current && !current.assignable && (
        <span className="text-xs font-normal text-muted-foreground">
          {t('editor.retainedInactive')}
        </span>
      )}
      {canLookup && result.data && result.data.totalPages > 1 && (
        <div className="flex items-center justify-between text-xs text-muted-foreground">
          <Button
            size="sm"
            variant="ghost"
            disabled={page === 0 || result.isFetching}
            onClick={() => setPage((old) => old - 1)}
          >
            {t('actions.previous')}
          </Button>
          <span>
            {t('editor.page', {
              page: page + 1,
              pages: result.data.totalPages,
            })}
          </span>
          <Button
            size="sm"
            variant="ghost"
            disabled={page + 1 >= result.data.totalPages || result.isFetching}
            onClick={() => setPage((old) => old + 1)}
          >
            {t('actions.next')}
          </Button>
        </div>
      )}
    </div>
  )
}

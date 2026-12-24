import type { ProductDraftErrors } from '../model/productDraft'
import { CatalogPicker } from './CatalogPicker'
import type { ProductView } from '@/shared/api/generated/model'

export function CategoryPicker({
  value,
  shopId,
  current,
  canLookup,
  disabled,
  error,
  onChange,
}: {
  value: string
  shopId: string
  current?: ProductView['category'] | undefined
  canLookup: boolean
  disabled?: boolean | undefined
  error?: ProductDraftErrors['categoryId'] | undefined
  onChange: (value: string) => void
}) {
  return (
    <CatalogPicker
      kind="category"
      shopId={shopId}
      value={value}
      current={current}
      canLookup={canLookup}
      disabled={disabled}
      error={error}
      onChange={onChange}
    />
  )
}

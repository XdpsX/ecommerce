import { CatalogPicker } from './CatalogPicker'
import type { ProductView } from '@/shared/api/generated/model'

export function BrandPicker({
  value,
  shopId,
  current,
  canLookup,
  disabled,
  onChange,
}: {
  value: string
  shopId: string
  current?: NonNullable<ProductView['brand']> | undefined
  canLookup: boolean
  disabled?: boolean | undefined
  onChange: (value: string) => void
}) {
  return (
    <CatalogPicker
      kind="brand"
      shopId={shopId}
      value={value}
      current={current}
      canLookup={canLookup}
      disabled={disabled}
      onChange={onChange}
    />
  )
}

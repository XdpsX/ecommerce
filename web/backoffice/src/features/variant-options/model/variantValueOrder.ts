import type { VariantValue } from '@/shared/api/generated/model'

export function orderedVariantValueIds(values: VariantValue[]) {
  return [...values].sort((a, b) => a.position - b.position).map((v) => v.id)
}

export function isCompleteVariantValueOrder(
  order: string[],
  values: VariantValue[],
) {
  const expected = new Set(values.map((value) => value.id))

  return (
    order.length === expected.size &&
    new Set(order).size === expected.size &&
    order.every((id) => expected.has(id))
  )
}

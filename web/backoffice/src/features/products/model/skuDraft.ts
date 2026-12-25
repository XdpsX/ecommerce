export type SkuDraftItem = {
  code: string
  barcode: string
  selections: Record<string, string>
}

export function normalizeSkuCode(value: string) {
  return value.trim().toLocaleUpperCase('en-US')
}

export function normalizeBarcode(value: string) {
  const trimmed = value.trim()

  return trimmed || null
}

export function skuCombinationKey(selections: Record<string, string>) {
  return Object.entries(selections)
    .filter(([, valueId]) => valueId)
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([optionId, valueId]) => `${optionId}=${valueId}`)
    .join(';')
}

export function skuMatrixCount(valueCounts: number[]) {
  return valueCounts.reduce((count, values) => count * values, 1)
}

export function buildSkuMatrix(valueSelections: Record<string, string[]>) {
  const dimensions = Object.entries(valueSelections).map(
    ([optionId, values]) => [optionId, [...new Set(values)]] as const,
  )
  const total = skuMatrixCount(dimensions.map(([, values]) => values.length))
  if (
    !dimensions.length ||
    dimensions.some(([, values]) => !values.length) ||
    total > 100
  ) {
    return { total, combinations: [] as Record<string, string>[] }
  }

  let combinations: Record<string, string>[] = [{}]
  for (const [optionId, values] of dimensions) {
    combinations = combinations.flatMap((combination) =>
      values.map((valueId) => ({ ...combination, [optionId]: valueId })),
    )
  }

  return { total, combinations }
}

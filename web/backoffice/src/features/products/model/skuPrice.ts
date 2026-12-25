const maxPrice = 999_999_999_999n

export function isSkuAmount(value: string) {
  return /^(0|[1-9][0-9]{0,11})$/.test(value) && BigInt(value) <= maxPrice
}

export function validSaleTuple(
  base: string,
  sale: string,
  starts: string,
  ends: string,
) {
  if (!sale) return !starts && !ends
  if (!isSkuAmount(base) || !isSkuAmount(sale) || BigInt(sale) >= BigInt(base))
    return false
  const start = Date.parse(starts)
  const end = Date.parse(ends)
  const timestampPattern =
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?(?:Z|[+-](?:0\d|1\d|2[0-3]):[0-5]\d)$/

  return Boolean(
    starts &&
    ends &&
    timestampPattern.test(starts) &&
    timestampPattern.test(ends) &&
    Number.isFinite(start) &&
    Number.isFinite(end) &&
    start < end,
  )
}

export function effectiveSkuPrice(
  base: string | null,
  sale: string | null,
  starts: string | null,
  ends: string | null,
  asOf: string,
) {
  if (!base) return null
  if (!sale || !starts || !ends) return base
  const now = Date.parse(asOf)

  return Date.parse(starts) <= now && now < Date.parse(ends) ? sale : base
}

export function formatVnd(value: string | null, locale: string) {
  return value === null
    ? null
    : `${new Intl.NumberFormat(locale).format(BigInt(value))} VND`
}

export function money(amount: string, currency: string, locale: string) {
  return BigInt(amount).toLocaleString(locale, {
    style: 'currency',
    currency,
    currencyDisplay: 'code',
  })
}

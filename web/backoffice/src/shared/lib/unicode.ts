export const DESCRIPTION_MAX_CODE_POINTS = 4000

export function codePointLength(value: string) {
  return [...value].length
}

export function limitCodePoints(value: string, max: number) {
  return [...value].slice(0, max).join('')
}

export function trimAndNormalizeNfc(value: string) {
  let start = 0
  let end = value.length
  while (start < end && value.charCodeAt(start) <= 0x20) start++
  while (end > start && value.charCodeAt(end - 1) <= 0x20) end--

  return value.slice(start, end).normalize('NFC')
}

export function validDatabaseText(value: string) {
  if (value.includes('\u0000')) return false
  for (let index = 0; index < value.length; index++) {
    const unit = value.charCodeAt(index)
    if (unit >= 0xd800 && unit <= 0xdbff) {
      const next = value.charCodeAt(index + 1)
      if (!(next >= 0xdc00 && next <= 0xdfff)) return false
      index++
    } else if (unit >= 0xdc00 && unit <= 0xdfff) return false
  }

  return true
}

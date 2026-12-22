export const DESCRIPTION_MAX_CODE_POINTS = 4000

export function codePointLength(value: string) {
  return [...value].length
}

export function limitCodePoints(value: string, max: number) {
  return [...value].slice(0, max).join('')
}

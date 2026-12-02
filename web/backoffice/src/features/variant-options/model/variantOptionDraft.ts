import type {
  CreateVariantOption,
  Status,
  UpdateVariantOption,
  VariantOption,
} from '@/shared/api/generated/model'

export type VariantOptionDraft = { name: string; status: Status }
export type VariantValueDraft = {
  name: string
  code: string
  status: Status
}

export const initialOptionDraft = (
  option?: VariantOption,
): VariantOptionDraft =>
  option
    ? { name: option.name, status: option.status }
    : { name: '', status: 'INACTIVE' }

export const initialValueDraft = (): VariantValueDraft => ({
  name: '',
  code: '',
  status: 'INACTIVE',
})

export function normalizedLength(value: string) {
  return [...value.trim().normalize('NFC')].length
}

export function validVariantCode(value: string) {
  return value.length <= 64 && /^[a-z][a-z0-9]*(?:_[a-z0-9]+)*$/.test(value)
}

export function createOptionBody(
  draft: VariantOptionDraft,
  code: string,
): CreateVariantOption {
  return {
    name: draft.name.trim().normalize('NFC'),
    status: draft.status,
    ...(code ? { code } : {}),
  }
}

export function updateOptionBody(
  draft: VariantOptionDraft,
  expectedVersion: number,
): UpdateVariantOption {
  return {
    name: draft.name.trim().normalize('NFC'),
    status: draft.status,
    expectedVersion,
  }
}

export function isValidName(value: string) {
  const length = normalizedLength(value)

  return length >= 1 && length <= 100
}

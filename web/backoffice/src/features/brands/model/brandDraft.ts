import type {
  Brand,
  CreateBrand,
  UpdateBrand,
} from '@/shared/api/generated/model'

export type BrandDraft = {
  name: string
  slug: string
  description: string
  status: 'ACTIVE' | 'INACTIVE'
  visibility: 'PUBLIC' | 'PRIVATE'
  logoAction: 'KEEP' | 'SET' | 'REMOVE'
  logoAssetId?: string | undefined
}

export function initialBrandDraft(brand?: Brand): BrandDraft {
  return brand
    ? {
        name: brand.name,
        slug: brand.slug,
        description: brand.description ?? '',
        status: brand.status,
        visibility: brand.visibility,
        logoAction: 'KEEP',
      }
    : {
        name: '',
        slug: '',
        description: '',
        status: 'INACTIVE',
        visibility: 'PRIVATE',
        logoAction: 'KEEP',
      }
}

export function normalizedNameLength(value: string) {
  return [...value.trim().normalize('NFC')].length
}
export function validBrandSlug(value: string) {
  return value.length <= 100 && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(value)
}

export function createBrandBody(draft: BrandDraft): CreateBrand {
  const name = draft.name.trim().normalize('NFC')
  const description = draft.description.trim()

  return {
    name,
    ...(draft.slug.trim() ? { slug: draft.slug.trim() } : {}),
    ...(description ? { description } : {}),
    ...(draft.logoAction === 'SET' && draft.logoAssetId
      ? { logoAssetId: draft.logoAssetId }
      : {}),
    status: draft.status,
    visibility: draft.visibility,
  }
}

export function updateBrandBody(
  draft: BrandDraft,
  expectedVersion: number,
): UpdateBrand {
  const name = draft.name.trim().normalize('NFC')
  const description = draft.description.trim()

  return {
    name,
    slug: draft.slug.trim(),
    ...(description ? { description } : { description: null }),
    logoAction: draft.logoAction,
    ...(draft.logoAction === 'SET' && draft.logoAssetId
      ? { logoAssetId: draft.logoAssetId }
      : {}),
    status: draft.status,
    visibility: draft.visibility,
    expectedVersion,
  }
}

import type { CreateShop, Shop, UpdateShop } from '@/shared/api/generated/model'

export type ShopDraft = {
  ownerId: string
  name: string
  slug: string
  description: string
  visibility: 'PUBLIC' | 'PRIVATE'
  slugEdited: boolean
}

export function suggestShopSlug(name: string) {
  return name
    .trim()
    .normalize('NFD')
    .replace(/đ/gi, 'd')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 100)
    .replace(/-+$/g, '')
}

export function initialShopDraft(shop?: Shop): ShopDraft {
  return shop
    ? {
        ownerId: shop.ownerId,
        name: shop.name,
        slug: shop.slug,
        description: shop.description ?? '',
        visibility: shop.visibility,
        slugEdited: true,
      }
    : {
        ownerId: '',
        name: '',
        slug: '',
        description: '',
        visibility: 'PRIVATE',
        slugEdited: false,
      }
}

export function changeShopName(draft: ShopDraft, name: string): ShopDraft {
  return {
    ...draft,
    name,
    slug: draft.slugEdited ? draft.slug : suggestShopSlug(name),
  }
}

export function changeShopSlug(draft: ShopDraft, slug: string): ShopDraft {
  return { ...draft, slug, slugEdited: true }
}

export function regenerateShopSlug(draft: ShopDraft): ShopDraft {
  return { ...draft, slug: suggestShopSlug(draft.name), slugEdited: false }
}

export function validShopSlug(value: string) {
  return value.length <= 100 && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(value)
}

export function createShopBody(draft: ShopDraft): CreateShop {
  return {
    ownerId: draft.ownerId,
    name: draft.name.trim().normalize('NFC'),
    slug: draft.slug,
    ...(draft.description.trim()
      ? { description: draft.description.trim() }
      : {}),
    currency: 'VND',
  }
}

export function updateShopBody(
  draft: ShopDraft,
  expectedVersion: number,
): UpdateShop {
  return {
    name: draft.name.trim().normalize('NFC'),
    slug: draft.slug,
    ...(draft.description.trim()
      ? { description: draft.description.trim() }
      : { description: null }),
    visibility: draft.visibility,
    expectedVersion,
  }
}

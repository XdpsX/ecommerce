import type {
  Category,
  CreateCategory,
  UpdateCategory,
} from '@/shared/api/generated/model'

export type CategoryDraft = {
  name: string
  slug: string
  description: string
  status: 'ACTIVE' | 'INACTIVE'
  visibility: 'PUBLIC' | 'PRIVATE'
  parentId: string
  imageAction: 'KEEP' | 'SET' | 'REMOVE'
  imageAssetId?: string | undefined
}

export function initialCategoryDraft(
  category?: Category,
  parentId?: string,
): CategoryDraft {
  return {
    name: category?.name ?? '',
    slug: category?.slug ?? '',
    description: category?.description ?? '',
    status: category?.status ?? 'INACTIVE',
    visibility: category?.visibility ?? 'PRIVATE',
    parentId: category?.parentId ?? parentId ?? '',
    imageAction: 'KEEP',
    imageAssetId: undefined,
  }
}

export function createCategoryBody(draft: CategoryDraft): CreateCategory {
  return {
    name: draft.name.trim(),
    ...(draft.slug.trim() ? { slug: draft.slug.trim() } : {}),
    description: draft.description.trim() || null,
    ...(draft.imageAction === 'SET' && draft.imageAssetId
      ? { imageAssetId: draft.imageAssetId }
      : {}),
    parentId: draft.parentId || null,
    status: draft.status,
    visibility: draft.visibility,
  }
}

export function updateCategoryBody(
  draft: CategoryDraft,
  expectedVersion: number,
): UpdateCategory {
  return {
    name: draft.name.trim(),
    slug: draft.slug.trim(),
    description: draft.description.trim() || null,
    imageAction: draft.imageAction,
    ...(draft.imageAction === 'SET' && draft.imageAssetId
      ? { imageAssetId: draft.imageAssetId }
      : {}),
    status: draft.status,
    visibility: draft.visibility,
    expectedVersion,
  }
}

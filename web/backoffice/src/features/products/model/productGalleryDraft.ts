import type {
  ProductGalleryRequest,
  ProductGalleryView,
  PublicMediaImage,
} from '@/shared/api/generated/model'

export type GallerySlot = {
  key: string
  id: string | null
  mediaId: string | null
  image: PublicMediaImage | null
  skuReferenceCount: number
  file?: File | undefined
  state: 'ready' | 'queued' | 'uploading' | 'failed'
  attempt: number
  resume: boolean
}

export type GalleryDraft = {
  original: ProductGalleryView
  entries: GallerySlot[]
  clearSkuImageEntryIds: string[]
}

export function galleryDraft(view: ProductGalleryView): GalleryDraft {
  return {
    original: view,
    entries: view.entries.map((entry) => ({
      key: entry.id,
      id: entry.id,
      mediaId: entry.mediaId,
      image: entry.image,
      skuReferenceCount: entry.skuReferenceCount,
      state: 'ready',
      attempt: 0,
      resume: false,
    })),
    clearSkuImageEntryIds: [],
  }
}

export function galleryBody(
  draft: GalleryDraft,
  expectedVersion = draft.original.version,
): ProductGalleryRequest {
  if (draft.entries.some((entry) => entry.state !== 'ready' || !entry.mediaId))
    throw new Error('Gallery contains unresolved uploads')

  return {
    expectedVersion,
    entries: draft.entries.map((entry) => ({
      id: entry.id,
      mediaId: entry.mediaId!,
    })),
    clearSkuImageEntryIds: draft.clearSkuImageEntryIds,
  }
}

export function galleryMatches(
  body: ProductGalleryRequest,
  current: ProductGalleryView,
) {
  return (
    body.entries.length === current.entries.length &&
    body.entries.every((entry, index) => {
      const saved = current.entries[index]!

      return (
        entry.mediaId === saved.mediaId &&
        (entry.id === null || entry.id === saved.id)
      )
    }) &&
    body.clearSkuImageEntryIds.every(
      (id) => !current.entries.some((entry) => entry.id === id),
    )
  )
}

export function galleryChanged(draft: GalleryDraft) {
  return (
    draft.entries.some((entry) => entry.state !== 'ready') ||
    !galleryMatches(galleryBody(draft), draft.original)
  )
}

export function moveGallerySlot(
  entries: GallerySlot[],
  index: number,
  direction: -1 | 1,
) {
  const result = [...entries]
  const target = index + direction
  if (target < 0 || target >= entries.length) return result
  ;[result[index], result[target]] = [result[target]!, result[index]!]

  return result
}

export function queuedGallerySlots(entries: GallerySlot[]) {
  const running = entries.filter((entry) => entry.state === 'uploading')

  return entries
    .filter((entry) => entry.state === 'queued')
    .slice(0, Math.max(0, 2 - running.length))
    .map((entry) => entry.key)
}

import {
  galleryBody,
  galleryChanged,
  galleryDraft,
  galleryMatches,
  moveGallerySlot,
  queuedGallerySlots,
} from './productGalleryDraft'
import type { ProductGalleryView } from '@/shared/api/generated/model'
import { expect, it } from 'vitest'

const view: ProductGalleryView = {
  productId: 'product',
  version: 7,
  clearedSkuImageCount: 0,
  entries: ['one', 'two'].map((id, position) => ({
    id,
    mediaId: `media-${id}`,
    position,
    image: {
      id: `media-${id}`,
      url: 'https://image',
      thumbnailUrl: 'https://thumb',
      previewUrl: 'https://preview',
    },
    skuReferenceCount: 0,
  })),
}

it('keeps the original shared version and stable IDs while reordering', () => {
  const draft = galleryDraft(view)
  expect(galleryChanged(draft)).toBe(false)
  draft.entries = moveGallerySlot(draft.entries, 1, -1)
  expect(galleryChanged(draft)).toBe(true)
  expect(galleryBody(draft)).toEqual({
    expectedVersion: 7,
    entries: [
      { id: 'two', mediaId: 'media-two' },
      { id: 'one', mediaId: 'media-one' },
    ],
    clearSkuImageEntryIds: [],
  })
  expect(view.entries[0]?.id).toBe('one')
})

it('recognizes committed new entries by Media and authoritative order without retrying creation', () => {
  const body = {
    expectedVersion: 6,
    entries: [
      { id: null, mediaId: 'media-one' },
      { id: 'two', mediaId: 'media-two' },
    ],
    clearSkuImageEntryIds: ['removed'],
  }
  expect(galleryMatches(body, view)).toBe(true)
  expect(
    galleryMatches({ ...body, entries: [...body.entries].reverse() }, view),
  ).toBe(false)
  expect(
    galleryMatches({ ...body, clearSkuImageEntryIds: ['one'] }, view),
  ).toBe(false)
})

it('admits two uploads, retains failed slots, and refuses to save unresolved work', () => {
  const draft = galleryDraft(view)
  draft.entries = [0, 1, 2, 3].map((index) => ({
    ...draft.entries[0]!,
    key: String(index),
    state: index === 0 ? 'uploading' : index === 1 ? 'failed' : 'queued',
  }))
  expect(queuedGallerySlots(draft.entries)).toEqual(['2'])
  expect(() => galleryBody(draft)).toThrow('unresolved uploads')
  draft.entries[0]!.state = 'ready'
  expect(queuedGallerySlots(draft.entries)).toEqual(['2', '3'])
})

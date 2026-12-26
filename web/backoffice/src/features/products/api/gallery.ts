import {
  getProductGallery,
  updateProductGallery,
} from '@/shared/api/generated/backoffice'
import type { ProductGalleryRequest } from '@/shared/api/generated/model'
import { queryOptions } from '@tanstack/react-query'

export const galleryKey = (
  generation: number,
  subject: string | undefined,
  shopId: string,
  productId: string,
) => ['products', generation, subject, shopId, 'gallery', productId] as const

export const galleryApi = {
  get: (shopId: string, productId: string, signal?: AbortSignal) =>
    getProductGallery(shopId, productId, undefined, signal),
  update: (shopId: string, productId: string, body: ProductGalleryRequest) =>
    updateProductGallery(shopId, productId, body),
}

export function galleryQuery(
  generation: number,
  subject: string | undefined,
  shopId: string,
  productId: string,
) {
  return queryOptions({
    queryKey: galleryKey(generation, subject, shopId, productId),
    queryFn: ({ signal }) => galleryApi.get(shopId, productId, signal),
    enabled: Boolean(subject),
    retry: false,
  })
}

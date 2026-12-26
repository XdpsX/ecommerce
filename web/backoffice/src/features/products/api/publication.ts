import {
  getProductPublication,
  updateProductPublication,
} from '@/shared/api/generated/backoffice'
import type { ProductPublicationRequest } from '@/shared/api/generated/model'

export const publicationApi = {
  get: (shopId: string, productId: string) =>
    getProductPublication(shopId, productId),
  update: (
    shopId: string,
    productId: string,
    body: ProductPublicationRequest,
  ) => updateProductPublication(shopId, productId, body),
}

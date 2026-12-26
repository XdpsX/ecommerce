import {
  createSkuBatch,
  findShopSkuByCode,
  getProductOptions,
  getProductSku,
  listAssignableVariantOptions,
  listAssignableVariantValues,
  listProductSkus,
  lookupProductSkuCombinations,
  updateProductOptions,
  updateProductSku,
  updateProductSkuImage,
  updateProductSkuPrice,
} from '@/shared/api/generated/backoffice'
import type {
  FindShopSkuByCodeParams,
  ListAssignableVariantOptionsParams,
  ListAssignableVariantValuesParams,
  ListProductSkusParams,
  ProductOptionsRequest,
  SkuBatchCreateRequest,
  SkuCombinationLookupRequest,
  SkuImageRequest,
  SkuPriceRequest,
  SkuUpdateRequest,
} from '@/shared/api/generated/model'
import { queryOptions } from '@tanstack/react-query'

export const skuKeys = {
  root: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    productId: string,
  ) => ['products', generation, subject, shopId, 'sku', productId] as const,
  options: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    productId: string,
  ) =>
    [
      ...skuKeys.root(generation, subject, shopId, productId),
      'options',
    ] as const,
  list: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    productId: string,
    params: ListProductSkusParams,
  ) =>
    [
      ...skuKeys.root(generation, subject, shopId, productId),
      'list',
      params,
    ] as const,
  combinations: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    productId: string,
    keys: string[],
  ) =>
    [
      ...skuKeys.root(generation, subject, shopId, productId),
      'combinations',
      keys,
    ] as const,
  optionLookup: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    params: ListAssignableVariantOptionsParams,
  ) =>
    ['products', generation, subject, shopId, 'sku-options', params] as const,
  valueLookup: (
    generation: number,
    subject: string | undefined,
    shopId: string,
    optionId: string,
    params: ListAssignableVariantValuesParams,
  ) =>
    [
      'products',
      generation,
      subject,
      shopId,
      'sku-values',
      optionId,
      params,
    ] as const,
}

export const skuApi = {
  updateImage: (
    shopId: string,
    productId: string,
    skuId: string,
    body: SkuImageRequest,
  ) => updateProductSkuImage(shopId, productId, skuId, body),
  options: (shopId: string, productId: string, signal?: AbortSignal) =>
    getProductOptions(shopId, productId, undefined, signal),
  list: (
    shopId: string,
    productId: string,
    params: ListProductSkusParams,
    signal?: AbortSignal,
  ) => listProductSkus(shopId, productId, params, undefined, signal),
  combinations: (
    shopId: string,
    productId: string,
    body: SkuCombinationLookupRequest,
    signal?: AbortSignal,
  ) => lookupProductSkuCombinations(shopId, productId, body, undefined, signal),
  optionLookup: (
    shopId: string,
    params: ListAssignableVariantOptionsParams,
    signal?: AbortSignal,
  ) => listAssignableVariantOptions(shopId, params, undefined, signal),
  valueLookup: (
    shopId: string,
    optionId: string,
    params: ListAssignableVariantValuesParams,
    signal?: AbortSignal,
  ) => listAssignableVariantValues(shopId, optionId, params, undefined, signal),
  saveOptions: (
    shopId: string,
    productId: string,
    body: ProductOptionsRequest,
  ) => updateProductOptions(shopId, productId, body),
  createBatch: (
    shopId: string,
    productId: string,
    body: SkuBatchCreateRequest,
  ) => createSkuBatch(shopId, productId, body),
  update: (
    shopId: string,
    productId: string,
    skuId: string,
    body: SkuUpdateRequest,
  ) => updateProductSku(shopId, productId, skuId, body),
  updatePrice: (
    shopId: string,
    productId: string,
    skuId: string,
    body: SkuPriceRequest,
  ) => updateProductSkuPrice(shopId, productId, skuId, body),
  findExactCode: (
    shopId: string,
    params: FindShopSkuByCodeParams,
    signal?: AbortSignal,
  ) => findShopSkuByCode(shopId, params, undefined, signal),
  get: (
    shopId: string,
    productId: string,
    skuId: string,
    signal?: AbortSignal,
  ) => getProductSku(shopId, productId, skuId, undefined, signal),
}

export function skuOptionsQuery(
  generation: number,
  subject: string | undefined,
  shopId: string,
  productId: string,
) {
  return queryOptions({
    queryKey: skuKeys.options(generation, subject, shopId, productId),
    queryFn: ({ signal }) => skuApi.options(shopId, productId, signal),
    enabled: Boolean(subject && shopId && productId),
    retry: false,
  })
}

export function skuListQuery(
  generation: number,
  subject: string | undefined,
  shopId: string,
  productId: string,
  params: ListProductSkusParams,
) {
  return queryOptions({
    queryKey: skuKeys.list(generation, subject, shopId, productId, params),
    queryFn: ({ signal }) => skuApi.list(shopId, productId, params, signal),
    enabled: Boolean(subject && shopId && productId),
    retry: false,
  })
}

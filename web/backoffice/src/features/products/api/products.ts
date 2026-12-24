import {
  createProduct,
  getProduct,
  listAssignableBrands,
  listAssignableCategories,
  listProducts,
  suggestProductSlug,
  updateProduct,
} from '@/shared/api/generated/backoffice'
import type {
  ListAssignableBrandsParams,
  ListAssignableCategoriesParams,
  ListProductsParams,
  ProductCreateRequest,
  ProductUpdateRequest,
} from '@/shared/api/generated/model'
import { queryOptions } from '@tanstack/react-query'

export const productKeys = {
  all: ['products'] as const,
  list: (
    sessionGeneration: number,
    subject: string | undefined,
    shopId: string,
    params: ListProductsParams,
  ) =>
    ['products', sessionGeneration, subject, shopId, 'list', params] as const,
  detail: (
    sessionGeneration: number,
    subject: string | undefined,
    shopId: string,
    productId: string,
    entry: string,
  ) =>
    [
      'products',
      sessionGeneration,
      subject,
      shopId,
      'detail',
      productId,
      entry,
    ] as const,
  categories: (
    sessionGeneration: number,
    subject: string | undefined,
    shopId: string,
    params: ListAssignableCategoriesParams,
  ) =>
    [
      'products',
      sessionGeneration,
      subject,
      shopId,
      'categories',
      params,
    ] as const,
  brands: (
    sessionGeneration: number,
    subject: string | undefined,
    shopId: string,
    params: ListAssignableBrandsParams,
  ) =>
    ['products', sessionGeneration, subject, shopId, 'brands', params] as const,
}

export function productListOptions(
  sessionGeneration: number,
  subject: string | undefined,
  shopId: string,
  params: ListProductsParams,
) {
  return queryOptions({
    queryKey: productKeys.list(sessionGeneration, subject, shopId, params),
    queryFn: ({ signal }) => listProducts(shopId, params, undefined, signal),
    enabled: Boolean(subject && shopId),
    retry: false,
  })
}

export function productDetailOptions(
  sessionGeneration: number,
  subject: string | undefined,
  shopId: string,
  productId: string,
  entry: string,
) {
  return queryOptions({
    queryKey: productKeys.detail(
      sessionGeneration,
      subject,
      shopId,
      productId,
      entry,
    ),
    queryFn: ({ signal }) => getProduct(shopId, productId, undefined, signal),
    enabled: Boolean(subject && shopId && productId),
    retry: false,
  })
}

export function categoryFilterOptions(
  sessionGeneration: number,
  subject: string | undefined,
  shopId: string,
  params: ListAssignableCategoriesParams,
) {
  return queryOptions({
    queryKey: productKeys.categories(
      sessionGeneration,
      subject,
      shopId,
      params,
    ),
    queryFn: ({ signal }) =>
      listAssignableCategories(shopId, params, undefined, signal),
    enabled: Boolean(subject && shopId),
    retry: false,
  })
}

export function brandFilterOptions(
  sessionGeneration: number,
  subject: string | undefined,
  shopId: string,
  params: ListAssignableBrandsParams,
) {
  return queryOptions({
    queryKey: productKeys.brands(sessionGeneration, subject, shopId, params),
    queryFn: ({ signal }) =>
      listAssignableBrands(shopId, params, undefined, signal),
    enabled: Boolean(subject && shopId),
    retry: false,
  })
}

export const productApi = {
  create: (shopId: string, body: ProductCreateRequest, signal?: AbortSignal) =>
    createProduct(shopId, body, undefined, signal),
  update: (
    shopId: string,
    productId: string,
    body: ProductUpdateRequest,
    signal?: AbortSignal,
  ) => updateProduct(shopId, productId, body, undefined, signal),
  suggestSlug: (shopId: string, name: string, signal?: AbortSignal) =>
    suggestProductSlug(shopId, { name }, undefined, signal),
  get: (shopId: string, productId: string, signal?: AbortSignal) =>
    getProduct(shopId, productId, undefined, signal),
  findExactSlug: (shopId: string, slug: string, signal?: AbortSignal) =>
    listProducts(
      shopId,
      {
        slug,
        page: 0,
        size: 1,
      },
      undefined,
      signal,
    ),
}

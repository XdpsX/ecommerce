import { ApiError } from '@/shared/api/client'
import {
  activateShop,
  createShop,
  getIdentityAdministrator,
  getOwnedShop,
  getShop,
  getWorkspaceCapabilities,
  listIdentityAdministrators,
  listOwnedShops,
  listShops,
  updateOwnedShop,
  updateShop,
} from '@/shared/api/generated/backoffice'
import type {
  ActivateShop,
  CreateShop,
  ListIdentityAdministratorsParams,
  ListShopsParams,
  UpdateShop,
} from '@/shared/api/generated/model'
import { queryOptions, useQuery } from '@tanstack/react-query'

export const shopKeys = {
  all: (subject: string | undefined) => ['shops', subject] as const,
  workspace: (subject: string | undefined) => ['workspace', subject] as const,
  ownedList: (subject: string | undefined, page: number, size: number) =>
    ['shops', subject, 'owned-list', page, size] as const,
  ownedDetail: (subject: string | undefined, id: string, entry: string) =>
    ['shops', subject, 'owned-detail', id, entry] as const,
  list: (subject: string | undefined, params: ListShopsParams) =>
    ['shops', subject, 'list', params] as const,
  detail: (subject: string | undefined, id: string) =>
    ['shops', subject, 'detail', id] as const,
  administrators: (
    subject: string | undefined,
    params: ListIdentityAdministratorsParams,
  ) => ['shops', subject, 'identity-administrators', params] as const,
  administrator: (subject: string | undefined, id: string | undefined) =>
    ['shops', subject, 'identity-administrator', id] as const,
}

export const workspaceOptions = (subject: string | undefined) =>
  queryOptions({
    queryKey: shopKeys.workspace(subject),
    queryFn: ({ signal }) => getWorkspaceCapabilities(undefined, signal),
    enabled: Boolean(subject),
    staleTime: 0,
  })

export const ownedShopListOptions = (
  subject: string | undefined,
  page: number,
  size = 20,
) =>
  queryOptions({
    queryKey: shopKeys.ownedList(subject, page, size),
    queryFn: ({ signal }) => listOwnedShops({ page, size }, undefined, signal),
    enabled: Boolean(subject),
  })

export const ownedShopDetailOptions = (
  subject: string | undefined,
  id: string,
  entry: string,
) =>
  queryOptions({
    queryKey: shopKeys.ownedDetail(subject, id, entry),
    queryFn: ({ signal }) => getOwnedShop(id, undefined, signal),
    enabled: Boolean(subject && id),
    retry: (failureCount, error) =>
      !(
        error instanceof ApiError && [400, 401, 403, 404].includes(error.status)
      ) && failureCount < 2,
  })

export function shopListOptions(
  subject: string | undefined,
  params: ListShopsParams,
) {
  return queryOptions({
    queryKey: shopKeys.list(subject, params),
    queryFn: ({ signal }) => listShops(params, undefined, signal),
  })
}

export function shopDetailOptions(subject: string | undefined, id: string) {
  return queryOptions({
    queryKey: shopKeys.detail(subject, id),
    queryFn: ({ signal }) => getShop(id, undefined, signal),
  })
}

export function administratorListOptions(
  subject: string | undefined,
  params: ListIdentityAdministratorsParams,
) {
  return queryOptions({
    queryKey: shopKeys.administrators(subject, params),
    queryFn: ({ signal }) =>
      listIdentityAdministrators(params, undefined, signal),
  })
}

export function administratorDetailOptions(
  subject: string | undefined,
  id: string | undefined,
) {
  return queryOptions({
    queryKey: shopKeys.administrator(subject, id),
    queryFn: ({ signal }) => getIdentityAdministrator(id!, undefined, signal),
    enabled: Boolean(id),
  })
}

export function useShopList(
  subject: string | undefined,
  params: ListShopsParams,
) {
  return useQuery(shopListOptions(subject, params))
}

export const shopApi = {
  create: (body: CreateShop) => createShop(body),
  update: (id: string, body: UpdateShop) => updateShop(id, body),
  activate: (id: string, body: ActivateShop) => activateShop(id, body),
  get: getShop,
  updateOwned: updateOwnedShop,
  getOwned: getOwnedShop,
  listOwned: listOwnedShops,
  list: listShops,
}

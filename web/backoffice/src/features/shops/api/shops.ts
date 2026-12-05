import {
  activateShop,
  createShop,
  getIdentityAdministrator,
  getShop,
  listIdentityAdministrators,
  listShops,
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
  list: listShops,
}

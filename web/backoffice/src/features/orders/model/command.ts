import { ApiError } from '@/shared/api/client'
import {
  cancelOrder,
  confirmOrder,
  deliverOrder,
  shipOrder,
} from '@/shared/api/generated/backoffice'
import type {
  CancelOrderRequest,
  ConfirmOrderRequest,
  DeliverOrderRequest,
  OrderReceipt,
  OrderStatus,
  ShipOrderRequest,
} from '@/shared/api/generated/model'
import {
  codePointLength,
  trimAndNormalizeNfc,
  validDatabaseText,
} from '@/shared/lib/unicode'

type Command =
  | { action: 'CONFIRM'; body: ConfirmOrderRequest }
  | { action: 'CANCEL'; body: CancelOrderRequest }
  | { action: 'SHIP'; body: ShipOrderRequest }
  | { action: 'DELIVER'; body: DeliverOrderRequest }

export type Action = Command['action']
export const actions: Record<OrderStatus, Action[]> = {
  PLACED: ['CONFIRM', 'CANCEL'],
  CONFIRMED: ['SHIP', 'CANCEL'],
  SHIPPED: ['DELIVER'],
  DELIVERED: [],
  CANCELLED: [],
}
export function normalize(value: string) {
  const text = trimAndNormalizeNfc(value)

  return /^\p{Zs}*$/u.test(text) && !/[\u00a0\u2007\u202f]/u.test(text)
    ? ''
    : text
}
export function validField(value: string, limit: number) {
  return (
    validDatabaseText(value) &&
    codePointLength(normalize(value)) <= limit &&
    (limit !== 100 || !/[\p{Cc}]/u.test(value))
  )
}
export function makeCommand(
  action: Action,
  expectedVersion: number,
  carrier: string,
  tracking: string,
  reason: string,
): Command {
  const body = { commandId: crypto.randomUUID(), expectedVersion }
  switch (action) {
    case 'CONFIRM':
      return { action, body }
    case 'SHIP':
      return {
        action,
        body: {
          ...body,
          handoverConfirmed: true,
          carrier: normalize(carrier) || null,
          tracking: normalize(tracking) || null,
        },
      }
    case 'DELIVER':
      return { action, body: { ...body, deliveryAndCollectionConfirmed: true } }
    case 'CANCEL':
      return { action, body: { ...body, reason: normalize(reason) } }
  }
}
export function sendOrder(shopId: string, orderId: string, command: Command) {
  switch (command.action) {
    case 'CONFIRM':
      return confirmOrder(shopId, orderId, command.body)
    case 'SHIP':
      return shipOrder(shopId, orderId, command.body)
    case 'DELIVER':
      return deliverOrder(shopId, orderId, command.body)
    case 'CANCEL':
      return cancelOrder(shopId, orderId, command.body)
  }
}
export function matches(orderId: string, c: Command, r: OrderReceipt) {
  if (
    r.orderId !== orderId.toLowerCase() ||
    r.commandId !== c.body.commandId ||
    r.action !== c.action ||
    r.expectedVersion !== c.body.expectedVersion
  )
    return false
  if (c.action === 'SHIP')
    return (
      (r.carrier ?? null) === c.body.carrier &&
      (r.tracking ?? null) === c.body.tracking
    )

  return c.action !== 'CANCEL' || r.reason === c.body.reason
}
export function rejection(error: unknown, retry: boolean) {
  if (!(error instanceof ApiError)) return
  if (
    error.status === 409 &&
    [
      'ORDER_COMMAND_CONFLICT',
      'ORDER_VERSION_CONFLICT',
      'ORDER_TRANSITION_INVALID',
    ].includes(error.code)
  )
    return error.code
  if (retry) return
  if (error.code === 'WRITE_CONTENTION') return error.code
  if (error.status === 400) return 'invalid'
  if ([401, 403, 404].includes(error.status)) return 'denied'
}

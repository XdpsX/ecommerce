import {
  cancelAfterSales,
  openAfterSales,
  receiveAfterSales,
  recordAfterSalesRefund,
} from '@/shared/api/generated/backoffice'
import type {
  AfterSalesReceipt,
  CancelAfterSalesRequest,
  OpenAfterSalesRequest,
  ReceiveAfterSalesRequest,
  RefundAfterSalesRequest,
} from '@/shared/api/generated/model'

export type Command =
  | { action: 'OPEN'; body: OpenAfterSalesRequest }
  | { action: 'CANCEL'; body: CancelAfterSalesRequest }
  | { action: 'RECEIVE'; body: ReceiveAfterSalesRequest }
  | { action: 'RECORD_REFUND'; body: RefundAfterSalesRequest }
export function send(shop: string, id: string, c: Command) {
  switch (c.action) {
    case 'OPEN':
      return openAfterSales(shop, c.body)
    case 'CANCEL':
      return cancelAfterSales(shop, id, c.body)
    case 'RECEIVE':
      return receiveAfterSales(shop, id, c.body)
    case 'RECORD_REFUND':
      return recordAfterSalesRefund(shop, id, c.body)
  }
}
export function matches(
  shop: string,
  id: string,
  c: Command,
  r: AfterSalesReceipt,
) {
  if (
    r.shopId !== shop.toLowerCase() ||
    r.caseId !== id ||
    r.action !== c.action
  )
    return false
  if (c.action === 'OPEN')
    return (
      r.commandId === id &&
      r.orderId === c.body.orderId &&
      r.expectedVersion === c.body.expectedOrderVersion &&
      r.reason === c.body.reason &&
      !!r.noCodCollectedConfirmed === !!c.body.noCodCollectedConfirmed
    )
  if (
    r.commandId !== c.body.commandId ||
    r.expectedVersion !== c.body.expectedVersion
  )
    return false
  switch (c.action) {
    case 'CANCEL':
      return r.reason === c.body.reason
    case 'RECORD_REFUND':
      return (
        r.externalReference === c.body.externalReference &&
        (r.note ?? '') === (c.body.note ?? '')
      )
    case 'RECEIVE':
      return (
        r.inspectionNote === c.body.inspectionNote &&
        !!r.noCodCollectedConfirmed === !!c.body.noCodCollectedConfirmed &&
        r.lines?.length === c.body.lines.length &&
        c.body.lines.every((l) =>
          r.lines?.some(
            (s) =>
              s.skuId === l.skuId && s.restockQuantity === l.restockQuantity,
          ),
        )
      )
  }
}

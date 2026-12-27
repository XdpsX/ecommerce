import { orderQueries } from '../api/orders'
import { OrderActionDialog } from '../components/OrderActionDialog'
import {
  OrderError,
  PlacedAt,
  ReturnDisposition,
} from '../components/OrderFields'
import { type Action, actions } from '../model/command'
import { money } from '../model/money'
import { useSession } from '@/features/auth/session'
import { invalidateInventory } from '@/features/inventory/api/inventory'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { getSessionGeneration } from '@/shared/api/client'
import type { OrderDetail } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useSearch } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

const knownActions: Action[] = ['CONFIRM', 'SHIP', 'DELIVER', 'CANCEL']
function Snapshot({ order }: { order: OrderDetail }) {
  const { t, i18n } = useTranslation('orders')
  const format = (value: string) => money(value, order.currency, i18n.language)

  return (
    <>
      <section className="grid gap-3">
        <h2 className="text-xl font-semibold">{t('lines')}</h2>
        <p className="text-sm text-muted-foreground">
          {t('priced')} {new Date(order.pricedAt).toLocaleString(i18n.language)}
        </p>
        <ul className="divide-y divide-border border-y border-border">
          {order.lines.map((line) => (
            <li
              key={line.skuId}
              className="flex flex-wrap items-baseline justify-between gap-2 py-4"
            >
              <div>
                <strong>{line.productName}</strong> · {line.skuCode}
                {line.selections.map((s) => (
                  <p className="text-muted-foreground" key={s.optionId}>
                    {s.optionName} · {s.valueName}
                  </p>
                ))}
              </div>
              <p className="tabular-nums">
                {line.quantity} × {format(line.unitPrice)} ={' '}
                <strong>{format(line.lineTotal)}</strong>
              </p>
            </li>
          ))}
        </ul>
        <p className="text-end">
          {t('itemsTotal')}{' '}
          <strong className="tabular-nums">{format(order.total)}</strong>
        </p>
      </section>
      <section className="grid gap-2">
        <h2 className="text-xl font-semibold">{t('recipient')}</h2>
        <p>
          {order.recipientName} · {order.phone}
        </p>
        <p>{order.address}</p>
        {order.note && (
          <p className="whitespace-pre-wrap">
            {t('note')} · {order.note}
          </p>
        )}
      </section>
      <section className="grid gap-3">
        <h2 className="text-xl font-semibold">{t('timeline')}</h2>
        <ol className="divide-y divide-border">
          {order.timeline.map((event) => (
            <li key={event.commandId} className="grid gap-1 py-3">
              <strong>
                {t(event.status)} · {t(event.paymentStatus)}
              </strong>
              <p>
                {new Date(event.createdAt).toLocaleString(i18n.language)} ·{' '}
                {event.actorId}
              </p>
              {event.carrier && (
                <p>
                  {t('carrier')} · {event.carrier}
                </p>
              )}
              {event.tracking && (
                <p>
                  {t('tracking')} · {event.tracking}
                </p>
              )}
              {event.reason && (
                <p className="whitespace-pre-wrap">
                  {t('reason')} · {event.reason}
                </p>
              )}
              <p className="text-sm text-muted-foreground">
                {t('version')} {event.resultingVersion} · {t('commandId')}{' '}
                {event.commandId}
              </p>
            </li>
          ))}
        </ol>
      </section>
    </>
  )
}

type Props = {
  shopId: string
  orderId: string
  read: boolean
  write: boolean
  inventoryRead: boolean
}
export function OrderDetailPage({
  shopId,
  orderId,
  read,
  write,
  inventoryRead,
}: Props) {
  const { t, i18n } = useTranslation('orders')
  const { data: rights } = useWorkspaceCapabilities()
  const { subject } = useSession()
  const search = useSearch({ from: '/shops/$shopId/orders/$orderId' })
  const generation = getSessionGeneration()
  const client = useQueryClient()
  const [entry] = useState(() => crypto.randomUUID())
  const [editor, setEditor] = useState<{
    action: Action
    order?: OrderDetail
  }>()
  const queries = orderQueries(generation, subject, shopId)
  const query = useQuery({ ...queries.detail(orderId, entry), enabled: read })
  const order = read && query.isSuccess ? query.data : undefined
  function refresh(action: Action) {
    if (read) void client.invalidateQueries({ queryKey: queries.root })
    if (inventoryRead && (action === 'SHIP' || action === 'CANCEL'))
      void invalidateInventory(client, generation, subject, shopId)
  }

  return (
    <section className="grid min-w-0 gap-6 [overflow-wrap:anywhere]">
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          {t('shop')} /{' '}
          <Link
            className="underline underline-offset-2"
            to="/shops/$shopId/orders"
            params={{ shopId }}
            search={search}
          >
            {t('title')}
          </Link>
        </p>
        <h1 className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight max-[47.5rem]:text-[1.5625rem]">
          {t('detail')}
        </h1>
        <p>{orderId}</p>
      </header>
      {!read ? (
        <p>{t('knownVersion')}</p>
      ) : query.isPending ? (
        <p role="status">{t('loading')}</p>
      ) : query.isError ? (
        <OrderError error={query.error} retry={() => void query.refetch()} />
      ) : (
        order && (
          <div className="grid gap-3 border-y border-border py-4">
            <div className="flex flex-wrap justify-between gap-3">
              <div>
                {t('status')}
                <p className="text-xl font-semibold">{t(order.status)}</p>
              </div>
              <div>
                {t('payment')}
                <p className="text-xl font-semibold">
                  {t(order.paymentStatus)}
                </p>
              </div>
              <div>
                {t('total')}
                <p className="text-xl font-semibold tabular-nums">
                  {money(order.total, order.currency, i18n.language)}
                </p>
              </div>
            </div>
            <div className="flex flex-wrap justify-between gap-2">
              <PlacedAt order={order} />
              <p>
                {t('version')} {order.version}
              </p>
            </div>
            {(rights?.afterSalesRead || rights?.afterSalesWrite) &&
              (order.afterSales
                ? rights.afterSalesRead && (
                    <Link
                      className="text-primary underline"
                      to="/shops/$shopId/after-sales/$caseId"
                      params={{ shopId, caseId: order.afterSales.caseId }}
                      search={{
                        page: 0,
                        size: 20,
                        sort: 'createdAt',
                        direction: 'desc',
                      }}
                    >
                      {t('afterSales:title')}
                    </Link>
                  )
                : (order.status === 'DELIVERED' ||
                    order.status === 'SHIPPED') && (
                    <Link
                      className="text-primary underline"
                      to="/shops/$shopId/after-sales"
                      params={{ shopId }}
                      search={{
                        orderId,
                        page: 0,
                        size: 20,
                        sort: 'createdAt',
                        direction: 'desc',
                      }}
                    >
                      {t('afterSales:title')}
                    </Link>
                  ))}
            {order.afterSales && <ReturnDisposition order={order} />}
            {!order.afterSales && order.status === 'SHIPPED' && (
              <p>{t('shippedHelp')}</p>
            )}
            {(order.status === 'PLACED' || order.status === 'CONFIRMED') && (
              <p>{t('holds')}</p>
            )}
            <p className="text-sm text-muted-foreground">{t('settlement')}</p>
          </div>
        )
      )}
      {write && (!read || order) && (
        <div className="flex flex-wrap gap-2">
          {(order?.afterSales
            ? []
            : order
              ? actions[order.status]
              : knownActions
          ).map((action) => (
            <Button
              key={action}
              variant={action === 'CANCEL' || !read ? 'outline' : 'default'}
              onClick={() => setEditor(order ? { action, order } : { action })}
            >
              {t(action)}
            </Button>
          ))}
        </div>
      )}
      {order && <Snapshot order={order} />}
      {editor && (
        <OrderActionDialog
          {...editor}
          shopId={shopId}
          orderId={orderId}
          onClose={() => setEditor(undefined)}
          refresh={refresh}
        />
      )}
    </section>
  )
}

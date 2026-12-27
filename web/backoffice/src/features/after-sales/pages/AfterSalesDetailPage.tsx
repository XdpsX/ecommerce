import { afterSales, type Scope } from '../api/after-sales'
import {
  AfterSalesActionDialog,
  type Editor,
} from '../components/AfterSalesActionDialog'
import { CopyId } from '@/features/orders/components/CopyId'
import { money } from '@/features/orders/model/money'
import { Button } from '@/shared/components/ui/button'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearch } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function AfterSalesDetailPage({
  scope,
  caseId,
}: {
  scope: Scope
  caseId: string
}) {
  const { shopId, read, write } = scope
  const { t, i18n } = useTranslation('afterSales')
  const search = useSearch({ from: '/shops/$shopId/after-sales/$caseId' })
  const query = useQuery(afterSales(scope).detail(caseId))
  const detail = read && query.isSuccess ? query.data : undefined
  const order = detail?.order
  const [editor, setEditor] = useState<Editor>()
  const actions = !read
    ? (['RECEIVE', 'RECORD_REFUND', 'CANCEL'] as const)
    : detail?.state === 'OPEN'
      ? (['RECEIVE', 'CANCEL'] as const)
      : detail?.state === 'RECEIVED'
        ? (['RECORD_REFUND'] as const)
        : []

  return (
    <section className="grid min-w-0 gap-5 [overflow-wrap:anywhere]">
      <header className="grid gap-1">
        <Link
          className="w-fit text-primary underline"
          to="/shops/$shopId/after-sales"
          params={{ shopId }}
          search={search}
        >
          {t('title')}
        </Link>
        <h1 className="text-[1.75rem] font-[650] tracking-tight">
          {detail ? t(detail.kind) : t('caseId')}
        </h1>
        <p>
          {caseId} <CopyId id={caseId} />
        </p>
      </header>
      {!read ? (
        <p>{t('known')}</p>
      ) : query.isPending ? (
        <p role="status">{t('loading')}</p>
      ) : query.isError ? (
        <p role="alert">
          {t('missing')}{' '}
          <Button onClick={() => void query.refetch()}>{t('retry')}</Button>
        </p>
      ) : null}
      {detail && order && (
        <div className="grid gap-2 border-y py-4">
          <div className="flex flex-wrap justify-between gap-3 text-lg font-semibold">
            <span>
              {t(detail.state)} · {t('version')} {detail.version}
            </span>
            <span>{money(order.total, order.currency, i18n.language)}</span>
          </div>
          <p>
            {order.recipientName} · {t(order.status)} · {t(order.paymentStatus)}
          </p>
          <p>
            {t('orderId')}{' '}
            {scope.orderRead ? (
              <Link
                className="text-primary underline"
                to="/shops/$shopId/orders/$orderId"
                params={{ shopId, orderId: order.orderId }}
                search={{
                  page: 0,
                  size: 20,
                  sort: 'createdAt',
                  direction: 'desc',
                }}
              >
                {order.orderId}
              </Link>
            ) : (
              order.orderId
            )}
            <CopyId id={order.orderId} />
          </p>
          <p className="text-sm text-muted-foreground">
            {t('evidence')} {order.evidenceId} · {order.evidenceActor} ·{' '}
            {order.evidenceAt &&
              new Date(order.evidenceAt).toLocaleString(i18n.language)}
          </p>
          {detail.state === 'CANCELLED' && order.eligible && write && (
            <Link
              to="/shops/$shopId/after-sales"
              params={{ shopId }}
              search={{
                page: 0,
                size: 20,
                sort: 'createdAt',
                direction: 'desc',
                orderId: order.orderId,
              }}
              className="text-primary underline"
            >
              {t('newAttempt')}
            </Link>
          )}
        </div>
      )}
      {write && (
        <div className="flex flex-wrap gap-2">
          {actions.map((action) => (
            <Button
              key={action}
              variant={action === 'CANCEL' ? 'outline' : 'default'}
              onClick={() =>
                setEditor({ action, ...(detail ? { detail } : {}), caseId })
              }
            >
              {t(action)}
            </Button>
          ))}
        </div>
      )}
      {detail && order && (
        <>
          <div>
            <h2 className="mb-2 text-lg font-semibold">{t('goods')}</h2>
            {order.lines.map((l) => (
              <div
                key={l.skuId}
                className="flex flex-wrap justify-between gap-2 border-b py-3"
              >
                <div>
                  {l.productName} · {l.skuCode}
                  <p className="text-sm text-muted-foreground">
                    {l.selections.map((s) => s.valueName).join(' / ')}
                  </p>
                </div>
                <span>
                  {l.quantity} ×{' '}
                  {money(l.unitPrice, order.currency, i18n.language)}
                </span>
              </div>
            ))}
          </div>
          <div>
            <h2 className="text-lg font-semibold">{t('history')}</h2>
            <ol>
              {detail.timeline.map((r) => (
                <li key={r.commandId} className="grid gap-1 border-b py-3">
                  <strong>
                    {t(r.action === 'OPEN' ? 'OPEN_CASE' : r.action)} ·{' '}
                    {t('version')} {r.resultingVersion}
                  </strong>
                  <p>{r.reason ?? r.inspectionNote ?? r.note}</p>
                  {r.noCodCollectedConfirmed && <p>{t('noCashRecorded')}</p>}
                  {r.lines?.map((l) => (
                    <p key={l.skuId}>
                      {order.lines.find((x) => x.skuId === l.skuId)?.skuCode} ·{' '}
                      {t('received')} {l.receivedQuantity} · {t('sellable')}{' '}
                      {l.restockQuantity}
                    </p>
                  ))}
                  {r.closureReason && (
                    <strong>{t('closure.' + r.closureReason)}</strong>
                  )}
                  {r.refundAmount && r.currency && (
                    <p>
                      {money(r.refundAmount, r.currency, i18n.language)} ·{' '}
                      {r.externalReference}
                    </p>
                  )}
                  <p className="text-sm text-muted-foreground">
                    {new Date(r.createdAt).toLocaleString(i18n.language)} ·{' '}
                    {r.actorId} · {r.commandId}
                  </p>
                </li>
              ))}
            </ol>
          </div>
        </>
      )}
      {editor && (
        <AfterSalesActionDialog
          scope={scope}
          editor={editor}
          onClose={() => setEditor(undefined)}
        />
      )}
    </section>
  )
}

import { afterSales, type Scope } from '../api/after-sales'
import { type Command, matches, send } from '../model/command'
import { normalize, validField } from '@/features/orders/model/command'
import { money } from '@/features/orders/model/money'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import {
  getAfterSales,
  getAfterSalesCommand,
  getAfterSalesContext,
} from '@/shared/api/generated/backoffice'
import type {
  AfterSalesContext,
  AfterSalesDetail,
  AfterSalesReceipt,
} from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetTitle,
} from '@/shared/components/ui/sheet'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { codePointLength } from '@/shared/lib/unicode'
import { uuid } from '@/shared/lib/uuid'
import { useQueryClient } from '@tanstack/react-query'
import { Link, useBlocker } from '@tanstack/react-router'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

export type Editor = {
  action: Command['action']
  detail?: AfterSalesDetail
  orderId?: string
  caseId?: string
}
type State =
  | { kind: 'editing' }
  | { kind: 'pending' | 'uncertain'; command: Command }
  | {
      kind: 'rejected'
      code: string
      latest?: AfterSalesDetail | AfterSalesContext
    }
  | { kind: 'resolved'; receipt: AfterSalesReceipt }
const field =
  'mt-1 w-full min-w-0 min-h-10 rounded-md border border-input bg-card px-3 py-2 focus-visible:outline-ring'
const blank = { skuId: '', count: '' }

export function AfterSalesActionDialog({
  scope,
  editor,
  onClose,
}: {
  scope: Scope
  editor: Editor
  onClose: () => void
}) {
  const { shopId, read, generation } = scope
  const { action } = editor
  const [startedWithRead] = useState(read)
  const editable = scope.write && read === startedWithRead
  const currentScope = useRef(scope)
  useEffect(() => {
    currentScope.current = scope
  }, [scope])
  const opening = action === 'OPEN',
    receiving = action === 'RECEIVE',
    refund = action === 'RECORD_REFUND'
  const label = opening ? 'OPEN_CASE' : action
  const { t, i18n } = useTranslation('afterSales')
  const client = useQueryClient()
  const [state, setState] = useState<State>({ kind: 'editing' })
  const [base, setBase] = useState(editor.detail)
  const [context, setContext] = useState<AfterSalesContext>()
  const [id, setId] = useState((opening ? editor.orderId : editor.caseId) ?? '')
  const [version, setVersion] = useState('')
  const [text, setText] = useState('')
  const [reference, setReference] = useState('')
  const [kind, setKind] = useState('')
  const [confirmed, setConfirmed] = useState(false)
  const [noCash, setNoCash] = useState(false)
  const [lines, setLines] = useState(
    () =>
      base?.order.lines.map((l) => ({ skuId: l.skuId, count: '' })) ?? [blank],
  )
  const [checking, setChecking] = useState(false)
  const [failed, setFailed] = useState(false)
  const lifetime = useRef<AbortController | null>(null)
  const busy = useRef(false)
  useEffect(() => {
    const c = new AbortController()
    lifetime.current = c

    return () => c.abort()
  }, [])
  const live = () =>
    !lifetime.current?.signal.aborted && generation === getSessionGeneration()
  const unknown = state.kind === 'pending' || state.kind === 'uncertain'
  const dirty =
    state.kind !== 'resolved' &&
    Boolean(
      unknown ||
      text ||
      reference ||
      confirmed ||
      noCash ||
      kind ||
      version ||
      lines.some((l) => l.count || (!base && l.skuId)),
    )
  const leave = useCallback(
    () => !dirty || window.confirm(t(unknown ? 'abandon' : 'discard')),
    [dirty, unknown, t],
  )
  useBlocker({ shouldBlockFn: () => !leave(), enableBeforeUnload: dirty })
  useEffect(() => registerNavigationGuard(leave), [leave])
  const order = read ? (context ?? base?.order) : undefined
  const needsKind = receiving || opening
  const failedDelivery = order
    ? order.status === 'SHIPPED'
    : kind === 'FAILED_DELIVERY'
  const expectedVersion =
    (opening ? context : base)?.version ??
    (/^\d+$/.test(version) ? Number(version) : NaN)
  const target = id.toLowerCase()
  const total = lines.reduce((sum, l) => sum + Number(l.count), 0)
  const validLines =
    lines.every(
      (l, i) =>
        uuid.test(l.skuId) &&
        /^\d{1,3}$/.test(l.count) &&
        Number(l.count) <= (order?.lines[i]?.quantity ?? 999),
    ) && new Set(lines.map((l) => l.skuId.toLowerCase())).size === lines.length
  const valid =
    uuid.test(id) &&
    Number.isSafeInteger(expectedVersion) &&
    (!opening || !read || context?.eligible) &&
    (!needsKind || ((read || kind) && (!failedDelivery || noCash))) &&
    validField(text, 500) &&
    (refund
      ? !!normalize(reference) && validField(reference, 100) && confirmed
      : !!normalize(text)) &&
    (!receiving || (confirmed && validLines))
  function make(): Command {
    const common = { commandId: crypto.randomUUID(), expectedVersion }
    const cash = failedDelivery
      ? { noCodCollectedConfirmed: true as const }
      : {}
    switch (action) {
      case 'OPEN':
        return {
          action,
          body: {
            caseId: common.commandId,
            orderId: target,
            expectedOrderVersion: expectedVersion,
            reason: normalize(text),
            ...cash,
          },
        }
      case 'CANCEL':
        return { action, body: { ...common, reason: normalize(text) } }
      case 'RECEIVE':
        return {
          action,
          body: {
            ...common,
            allUnitsReceived: true,
            inspectionNote: normalize(text),
            lines: lines.map((l) => ({
              skuId: l.skuId.toLowerCase(),
              restockQuantity: Number(l.count),
            })),
            ...cash,
          },
        }
      case 'RECORD_REFUND':
        return {
          action,
          body: {
            ...common,
            refundCompleted: true,
            externalReference: normalize(reference),
            ...(normalize(text) ? { note: normalize(text) } : {}),
          },
        }
    }
  }
  function resolve(c: Command, r: AfterSalesReceipt) {
    if (!matches(shopId, c.action === 'OPEN' ? c.body.caseId : target, c, r)) {
      setState({ kind: 'rejected', code: 'AFTER_SALES_COMMAND_CONFLICT' })

      return
    }
    setState({ kind: 'resolved', receipt: r })
    afterSales(currentScope.current).refresh(client, receiving)
  }
  async function submit(c: Command, retry = false) {
    if (!scope.write || busy.current || !live()) return
    busy.current = true
    setFailed(false)
    setState({ kind: 'pending', command: c })
    try {
      const r = await send(shopId, target, c)
      if (live()) resolve(c, r)
    } catch (error) {
      if (!live()) return
      if (
        error instanceof ApiError &&
        (error.status === 409 ||
          (!retry && [400, 401, 403, 404].includes(error.status)))
      )
        setState({ kind: 'rejected', code: error.code })
      else setState({ kind: 'uncertain', command: c })
    } finally {
      busy.current = false
    }
  }
  async function check() {
    if (busy.current || !live()) return
    busy.current = true
    setChecking(true)
    setFailed(false)
    const signal = lifetime.current?.signal
    try {
      if (state.kind === 'uncertain') {
        const c = state.command
        const commandId = c.action === 'OPEN' ? c.body.caseId : c.body.commandId
        const receipt = await getAfterSalesCommand(
          shopId,
          opening ? commandId : target,
          commandId,
          undefined,
          signal,
        )
        if (live()) resolve(c, receipt)
      } else {
        const current = opening
          ? await getAfterSalesContext(shopId, target, undefined, signal)
          : await getAfterSales(shopId, target, undefined, signal)
        if (!live()) return
        if (state.kind === 'rejected') setState({ ...state, latest: current })
        else if ('eligible' in current) setContext(current)
      }
    } catch {
      if (live()) setFailed(true)
    } finally {
      busy.current = false
      if (live()) setChecking(false)
    }
  }
  function review(current: AfterSalesDetail | AfterSalesContext) {
    if ('eligible' in current) setContext(current)
    else setBase(current)
    setConfirmed(false)
    setNoCash(false)
    setState({ kind: 'editing' })
  }
  const latest = state.kind === 'rejected' ? state.latest : undefined
  const canReview =
    latest &&
    ('eligible' in latest
      ? latest.eligible
      : latest.state === (refund ? 'RECEIVED' : 'OPEN'))
  function close() {
    if (leave()) onClose()
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) close()
      }}
    >
      <SheetContent
        closeLabel={t('close')}
        className="p-5 [overflow-wrap:anywhere] data-[side=right]:w-full max-[761px]:max-w-full! data-[side=right]:sm:max-w-[37.5rem]"
      >
        <SheetTitle className="pr-10">{t(label)}</SheetTitle>
        <SheetDescription>{t('help.' + action)}</SheetDescription>
        <div className="grid min-h-0 gap-4 overflow-y-auto p-1">
          {refund && <p className="font-semibold">{t('warning')}</p>}
          {!editable && !unknown && state.kind !== 'resolved' && (
            <p role="alert">{t('rightsChanged')}</p>
          )}
          {order && (
            <section className="grid gap-1 border-y py-3">
              <strong>
                {order.recipientName} ·{' '}
                {money(order.total, order.currency, i18n.language)}
              </strong>
              <p>
                {t(order.status)} · {t(order.paymentStatus)} · {t('version')}{' '}
                {expectedVersion}
              </p>
              {opening &&
                order.lines.map((l) => (
                  <p key={l.skuId}>
                    {l.quantity} × {l.productName} · {l.skuCode}
                  </p>
                ))}
              {opening && !context?.eligible && (
                <p role="alert">{t('ineligible')}</p>
              )}
            </section>
          )}
          {editable && (
            <fieldset
              className="grid min-w-0 gap-4"
              disabled={state.kind !== 'editing' || checking}
            >
              {opening || !editor.caseId ? (
                <label>
                  {t(opening ? 'orderId' : 'caseId')} *
                  <input
                    className={field}
                    value={id}
                    onChange={(e) => {
                      setId(e.target.value)
                      setVersion('')
                      setKind('')
                      setLines([blank])
                      setText('')
                      setReference('')
                      setConfirmed(false)
                      setContext(undefined)
                      setNoCash(false)
                      setFailed(false)
                    }}
                  />
                </label>
              ) : (
                <p>
                  {t('caseId')} {id}
                </p>
              )}
              {opening && read && (
                <Button
                  variant="outline"
                  disabled={!uuid.test(id)}
                  onClick={() => void check()}
                >
                  {t('lookup')}
                </Button>
              )}
              {!read && (
                <>
                  <label>
                    {t('version')} *
                    <input
                      className={field}
                      inputMode="numeric"
                      value={version}
                      onChange={(e) => {
                        setVersion(e.target.value)
                        setConfirmed(false)
                        setNoCash(false)
                      }}
                    />
                  </label>
                  {needsKind && (
                    <fieldset>
                      <legend>{t('kind')} *</legend>
                      {['FAILED_DELIVERY', 'CUSTOMER_RETURN'].map((k) => (
                        <label
                          key={k}
                          className="mr-4 inline-flex min-h-10 items-center gap-2"
                        >
                          <input
                            type="radio"
                            name="kind"
                            checked={kind === k}
                            onChange={() => {
                              setKind(k)
                              setConfirmed(false)
                              setNoCash(false)
                            }}
                          />
                          {t(k)}
                        </label>
                      ))}
                    </fieldset>
                  )}
                </>
              )}
              {needsKind && failedDelivery && (
                <>
                  <p>{t('discrepancy')}</p>
                  <label>
                    <input
                      type="checkbox"
                      checked={noCash}
                      onChange={(e) => setNoCash(e.target.checked)}
                    />{' '}
                    {t('cash')} *
                  </label>
                </>
              )}
              {receiving && (
                <>
                  {!read && <p>{t('manual')}</p>}
                  {lines.map((l, i) => {
                    const original = order?.lines[i]
                    function change(next: typeof l) {
                      setLines(lines.map((row, j) => (i === j ? next : row)))
                      setConfirmed(false)
                    }

                    return (
                      <div key={i} className="grid gap-2 border-b pb-3">
                        {original ? (
                          <strong>
                            {original.productName} · {original.skuCode} ×{' '}
                            {original.quantity}
                          </strong>
                        ) : (
                          <label>
                            {t('sku')} *
                            <input
                              className={field}
                              value={l.skuId}
                              onChange={(e) =>
                                change({ ...l, skuId: e.target.value })
                              }
                            />
                          </label>
                        )}
                        <label>
                          {t('sellable')} *
                          <input
                            className={field}
                            inputMode="numeric"
                            value={l.count}
                            onChange={(e) =>
                              change({ ...l, count: e.target.value })
                            }
                          />
                        </label>
                        {original && l.count && (
                          <p>
                            {t('remaining')}{' '}
                            {/^\d{1,3}$/.test(l.count) &&
                            Number(l.count) <= original.quantity
                              ? original.quantity - Number(l.count)
                              : t('invalid')}
                          </p>
                        )}
                        {!read && lines.length > 1 && (
                          <Button
                            variant="outline"
                            onClick={() => {
                              setLines(lines.filter((_, j) => j !== i))
                              setConfirmed(false)
                            }}
                          >
                            {t('remove')}
                          </Button>
                        )}
                      </div>
                    )
                  })}
                  {!read && lines.length < 50 && (
                    <Button
                      variant="outline"
                      onClick={() => {
                        setLines([...lines, blank])
                        setConfirmed(false)
                      }}
                    >
                      {t('add')}
                    </Button>
                  )}
                  {validLines && (
                    <strong role="status">
                      {t('addition')} {total}
                    </strong>
                  )}
                  {!failedDelivery && (
                    <p>
                      {order?.total === '0'
                        ? t('closure.ZERO_TOTAL')
                        : t('damage')}
                    </p>
                  )}
                </>
              )}
              {refund && (
                <>
                  <p>{read ? t('full') : t('verify')}</p>
                  <label>
                    {t('reference')} *
                    <input
                      className={field}
                      value={reference}
                      onChange={(e) => {
                        setReference(e.target.value)
                        setConfirmed(false)
                        setNoCash(false)
                      }}
                    />
                    {codePointLength(normalize(reference))} / 100
                  </label>
                </>
              )}
              <label>
                {t(refund ? 'note' : receiving ? 'inspection' : 'reason')}
                {!refund && ' *'}
                <textarea
                  rows={3}
                  className={field}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                />
                {codePointLength(normalize(text))} / 500
              </label>
              {(refund || receiving) && (
                <label>
                  <input
                    type="checkbox"
                    checked={confirmed}
                    onChange={(e) => setConfirmed(e.target.checked)}
                  />{' '}
                  {t(refund ? 'paid' : 'physical')} *
                </label>
              )}
            </fieldset>
          )}
          {unknown && (
            <p role="status">
              {t(state.kind)} ·{' '}
              {state.command.action === 'OPEN'
                ? state.command.body.caseId
                : state.command.body.commandId}
            </p>
          )}
          {failed && <p role="alert">{t(unknown ? 'unchecked' : 'missing')}</p>}
          {state.kind === 'rejected' && (
            <div role="alert">
              <p>
                {t('rejected')} · {state.code}
              </p>
              {read && latest && (
                <p>
                  {t('latest')} {expectedVersion} → {latest.version} ·{' '}
                  {t('eligible' in latest ? latest.status : latest.state)}
                </p>
              )}
            </div>
          )}
          {state.kind === 'resolved' && (
            <div role="status" className="grid gap-2">
              <strong>
                {t('resolved')} · {t(state.receipt.state)}
              </strong>
              <p>
                {state.receipt.caseId} · {t('version')}{' '}
                {state.receipt.resultingVersion}
              </p>
              {state.receipt.closureReason && (
                <p>{t('closure.' + state.receipt.closureReason)}</p>
              )}
              {state.receipt.refundAmount && state.receipt.currency && (
                <p>
                  {money(
                    state.receipt.refundAmount,
                    state.receipt.currency,
                    i18n.language,
                  )}{' '}
                  · {state.receipt.externalReference}
                </p>
              )}
              {read && opening && (
                <Link
                  className="text-primary underline"
                  to="/shops/$shopId/after-sales/$caseId"
                  params={{ shopId, caseId: state.receipt.caseId }}
                  search={{
                    page: 0,
                    size: 20,
                    sort: 'createdAt',
                    direction: 'desc',
                  }}
                >
                  {t('view')}
                </Link>
              )}
            </div>
          )}
        </div>
        <div className="flex flex-wrap gap-2">
          {editable && state.kind === 'editing' && (
            <Button
              disabled={!valid || checking}
              onClick={() => void submit(make())}
            >
              {t(label)}
            </Button>
          )}
          {scope.write && state.kind === 'uncertain' && (
            <Button
              disabled={checking}
              onClick={() => void submit(state.command, true)}
            >
              {t('retryExact')}
            </Button>
          )}
          {read &&
            (state.kind === 'uncertain' ||
              (editable && state.kind === 'rejected')) && (
              <Button
                disabled={checking}
                variant="outline"
                onClick={() => void check()}
              >
                {t(unknown ? 'check' : 'load')}
              </Button>
            )}
          {editable && latest && canReview && (
            <Button disabled={checking} onClick={() => review(latest)}>
              {t('review')}
            </Button>
          )}
          {editable && state.kind === 'rejected' && !read && (
            <Button
              onClick={() => {
                setVersion('')
                setConfirmed(false)
                setNoCash(false)
                setState({ kind: 'editing' })
              }}
            >
              {t('revise')}
            </Button>
          )}
          <Button variant="outline" onClick={close}>
            {t('close')}
          </Button>
        </div>
      </SheetContent>
    </Sheet>
  )
}

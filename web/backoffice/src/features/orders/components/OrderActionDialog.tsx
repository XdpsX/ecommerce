import {
  type Action,
  actions,
  makeCommand,
  matches,
  normalize,
  rejection,
  sendOrder,
  validField,
} from '../model/command'
import { money } from '../model/money'
import { getSessionGeneration } from '@/shared/api/client'
import { getOrder, getOrderCommand } from '@/shared/api/generated/backoffice'
import type { OrderDetail, OrderReceipt } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetTitle,
} from '@/shared/components/ui/sheet'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { useBlocker } from '@tanstack/react-router'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Command = ReturnType<typeof makeCommand>
type State =
  | { kind: 'editing' }
  | { kind: 'pending' | 'uncertain'; command: Command }
  | { kind: 'rejected'; error: string; latest?: OrderDetail }
  | { kind: 'resolved'; receipt: OrderReceipt }
type Props = {
  shopId: string
  orderId: string
  order?: OrderDetail
  action: Action
  onClose: () => void
  refresh: (action: Action) => void
}
const field =
  'mt-1 min-h-10 w-full rounded-md border border-input bg-card px-3 py-2 focus-visible:outline-ring'

export function OrderActionDialog({
  shopId,
  orderId,
  order,
  action,
  onClose,
  refresh,
}: Props) {
  const { t, i18n } = useTranslation('orders')
  const [base, setBase] = useState(order)
  const [version, setVersion] = useState('')
  const [carrier, setCarrier] = useState('')
  const [tracking, setTracking] = useState('')
  const [reason, setReason] = useState('')
  const [attested, setAttested] = useState(false)
  const [state, setState] = useState<State>({ kind: 'editing' })
  const [checking, setChecking] = useState(false)
  const [failed, setFailed] = useState(false)
  const busy = useRef(false)
  const lifetime = useRef<AbortController | null>(null)
  const generation = getSessionGeneration()
  useEffect(() => {
    const controller = new AbortController()
    lifetime.current = controller

    return () => controller.abort()
  }, [])
  const unknown = state.kind === 'uncertain' || state.kind === 'pending'
  const dirty =
    state.kind !== 'resolved' &&
    Boolean(unknown || carrier || tracking || reason || attested || version)
  const leave = useCallback(
    () => !dirty || window.confirm(t(unknown ? 'abandon' : 'discard')),
    [dirty, unknown, t],
  )
  useBlocker({ shouldBlockFn: () => !leave(), enableBeforeUnload: dirty })
  useEffect(() => registerNavigationGuard(leave), [leave])
  const expectedVersion =
    base?.version ?? (/^\d+$/.test(version) ? Number(version) : NaN)
  const requiresCheck = action === 'SHIP' || action === 'DELIVER'
  const invalidText =
    !validField(reason, 500) ||
    !validField(carrier, 100) ||
    !validField(tracking, 100)
  const valid =
    Number.isSafeInteger(expectedVersion) &&
    !invalidText &&
    (!requiresCheck || attested) &&
    (action !== 'CANCEL' || !!normalize(reason))
  const stale =
    state.kind === 'rejected' &&
    ['ORDER_VERSION_CONFLICT', 'ORDER_TRANSITION_INVALID'].includes(state.error)
  function resolve(command: Command, receipt: OrderReceipt) {
    if (!matches(orderId, command, receipt)) {
      setState({ kind: 'rejected', error: 'ORDER_COMMAND_CONFLICT' })

      return
    }
    setState({ kind: 'resolved', receipt })
    refresh(action)
  }
  async function submit(command: Command, retry = false) {
    if (busy.current) return
    busy.current = true
    setFailed(false)
    setState({ kind: 'pending', command })
    const signal = lifetime.current?.signal
    try {
      const receipt = await sendOrder(shopId, orderId, command)
      if (!signal?.aborted && generation === getSessionGeneration())
        resolve(command, receipt)
    } catch (error) {
      if (signal?.aborted || generation !== getSessionGeneration()) return
      const code = rejection(error, retry)
      setState(
        code
          ? { kind: 'rejected', error: code }
          : { kind: 'uncertain', command },
      )
    } finally {
      busy.current = false
    }
  }
  async function check() {
    if (busy.current || !base) return
    busy.current = true
    setChecking(true)
    setFailed(false)
    const signal = lifetime.current?.signal
    const current = () =>
      !signal?.aborted && generation === getSessionGeneration()
    try {
      if (state.kind === 'uncertain') {
        const receipt = await getOrderCommand(
          shopId,
          orderId,
          state.command.body.commandId,
          undefined,
          signal,
        )
        if (current()) resolve(state.command, receipt)
      } else if (stale) {
        const latest = await getOrder(shopId, orderId, undefined, signal)
        if (current()) {
          setState({ ...state, latest })
          refresh(action)
        }
      }
    } catch {
      if (current()) setFailed(true)
    } finally {
      busy.current = false
      if (current()) setChecking(false)
    }
  }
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
        <SheetTitle className="pr-10">{t(action)}</SheetTitle>
        <SheetDescription>{orderId}</SheetDescription>
        <div className="grid min-h-0 gap-4 overflow-y-auto p-1">
          <p>{t('help.' + action)}</p>
          {action === 'DELIVER' && <p>{t('settlement')}</p>}
          {base && (
            <p>
              {t(base.status)} · {t('version')} {base.version} ·{' '}
              {money(base.total, base.currency, i18n.language)}
            </p>
          )}
          <fieldset
            className="grid min-w-0 gap-4"
            disabled={state.kind !== 'editing'}
          >
            {!base && (
              <label>
                {t('version')}
                <input
                  inputMode="numeric"
                  className={field}
                  value={version}
                  onChange={(e) => setVersion(e.target.value)}
                />
              </label>
            )}
            {action === 'SHIP' && (
              <>
                <label>
                  {t('carrier')}
                  <input
                    className={field}
                    value={carrier}
                    onChange={(e) => setCarrier(e.target.value)}
                  />
                </label>
                <label>
                  {t('tracking')}
                  <input
                    className={field}
                    value={tracking}
                    onChange={(e) => setTracking(e.target.value)}
                  />
                </label>
              </>
            )}
            {action === 'CANCEL' && (
              <label>
                {t('reason')}
                <textarea
                  className={field}
                  rows={4}
                  required
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                />
              </label>
            )}
            {requiresCheck && (
              <label className="flex items-start gap-2">
                <input
                  type="checkbox"
                  className="mt-0.5 size-4 shrink-0"
                  checked={attested}
                  onChange={(e) => setAttested(e.target.checked)}
                />
                {t(action === 'SHIP' ? 'handover' : 'collection')}
              </label>
            )}
            {invalidText && <p role="alert">{t('invalid')}</p>}
          </fieldset>
          {unknown && (
            <>
              <p role="status">{t(state.kind)}</p>
              <p>
                {t('commandId')} {state.command.body.commandId}
              </p>
            </>
          )}
          {state.kind === 'resolved' && (
            <div role="status" className="grid gap-2">
              <strong>{t('saved')}</strong>
              <p>
                {t(state.receipt.status)} · {t(state.receipt.paymentStatus)} ·{' '}
                {t('version')} {state.receipt.resultingVersion}
              </p>
              <p>
                {new Date(state.receipt.createdAt).toLocaleString(
                  i18n.language,
                )}{' '}
                · {state.receipt.actorId}
              </p>
              <p>
                {t('commandId')} {state.receipt.commandId}
              </p>
            </div>
          )}
          {state.kind === 'rejected' && (
            <>
              <p role="alert">{t(state.error)}</p>
              {state.latest && (
                <p>
                  {t('current')} · {t(state.latest.status)} · {t('version')}{' '}
                  {state.latest.version}
                </p>
              )}
            </>
          )}
          {failed && <p role="alert">{t('failed')}</p>}
        </div>
        <div className="flex flex-wrap gap-2">
          {state.kind === 'editing' && (
            <Button
              disabled={!valid}
              onClick={() =>
                void submit(
                  makeCommand(
                    action,
                    expectedVersion,
                    carrier,
                    tracking,
                    reason,
                  ),
                )
              }
            >
              {t('submit')}
            </Button>
          )}
          {state.kind === 'uncertain' && (
            <>
              {base && (
                <Button disabled={checking} onClick={() => void check()}>
                  {t('check')}
                </Button>
              )}
              <Button
                variant="outline"
                disabled={checking}
                onClick={() => void submit(state.command, true)}
              >
                {t('repeat')}
              </Button>
            </>
          )}
          {stale && base && !state.latest && (
            <Button disabled={checking} onClick={() => void check()}>
              {t('load')}
            </Button>
          )}
          {state.kind === 'rejected' &&
            (!stale ||
              !base ||
              (state.latest &&
                actions[state.latest.status].includes(action))) && (
              <Button
                onClick={() => {
                  if (state.latest) setBase(state.latest)
                  setAttested(false)
                  setState({ kind: 'editing' })
                }}
              >
                {t(stale && base ? 'review' : 'edit')}
              </Button>
            )}
          <Button variant="outline" onClick={close}>
            {t('dismiss')}
          </Button>
        </div>
      </SheetContent>
    </Sheet>
  )
}

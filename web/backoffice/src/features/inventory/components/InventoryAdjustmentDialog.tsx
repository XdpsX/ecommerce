import {
  adjustInventory,
  getInventoryAdjustment,
  getInventoryItem,
} from '../api/inventory'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import {
  type InventoryAdjustmentRequest as Command,
  type InventoryAdjustmentView as Receipt,
  type InventoryItem,
  InventoryReason,
} from '@/shared/api/generated/model'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetTitle,
} from '@/shared/components/ui/sheet'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import {
  codePointLength,
  trimAndNormalizeNfc,
  validDatabaseText,
} from '@/shared/lib/unicode'
import { useBlocker } from '@tanstack/react-router'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type State =
  | { kind: 'editing' }
  | { kind: 'pending' | 'uncertain'; command: Command }
  | { kind: 'resolved'; receipt: Receipt }
  | { kind: 'rejected'; error: string; latest?: InventoryItem }

type Props = {
  shopId: string
  skuId: string
  item?: InventoryItem
  onClose: () => void
  onResolved: () => void
}
const field =
  'mt-1 min-h-10 w-full rounded-md border border-input bg-card px-3 py-2 focus-visible:outline-ring'
const max = 2147483647
function integer(value: string) {
  return /^\d+$/.test(value) && Number.isSafeInteger(Number(value))
    ? Number(value)
    : NaN
}
function signed(value: number) {
  return value > 0 ? '+' + value : String(value)
}
function rejection(error: unknown, retry: boolean) {
  if (!(error instanceof ApiError)) return
  if (error.status === 409 && error.code.startsWith('INVENTORY_'))
    return error.code
  if (retry) return
  if (error.code === 'WRITE_CONTENTION') return error.code
  if (error.status === 400) return 'invalid'
  if ([401, 403, 404].includes(error.status)) return 'denied'
}

export function InventoryAdjustmentDialog({
  shopId,
  skuId,
  item,
  onClose,
  onResolved,
}: Props) {
  const { t, i18n } = useTranslation('inventory')
  const [base, setBase] = useState(item)
  const [version, setVersion] = useState('')
  const [amount, setAmount] = useState('')
  const [increase, setIncrease] = useState(true)
  const [reason, setReason] = useState<InventoryReason>('CORRECTION')
  const [note, setNote] = useState('')
  const [counted, setCounted] = useState(false)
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
    Boolean(
      amount ||
      note ||
      version ||
      !increase ||
      reason !== 'CORRECTION' ||
      unknown,
    )
  const leave = useCallback(
    () =>
      !dirty ||
      window.confirm(t(unknown ? 'dialog.abandon' : 'dialog.discard')),
    [dirty, t, unknown],
  )
  useBlocker({ shouldBlockFn: () => !leave(), enableBeforeUnload: dirty })
  useEffect(() => registerNavigationGuard(leave), [leave])
  const expectedVersion = base?.version ?? integer(version)
  const units = integer(amount)
  const delta = increase ? units : -units
  const after = base ? base.onHand + delta : undefined
  const opening =
    expectedVersion === 0 && units === 0 && reason === 'CORRECTION'
  // Match Java String.isBlank after trim, preserving non-breaking spaces.
  const trimmed = trimAndNormalizeNfc(note)
  const normalized =
    /^\s*$/u.test(trimmed) && !/[\u00a0\u2007\u202f\ufeff]/u.test(trimmed)
      ? ''
      : trimmed
  const length = codePointLength(normalized)
  const problem =
    Number.isNaN(expectedVersion) ||
    Number.isNaN(units) ||
    units > max ||
    (!opening && units === 0) ||
    length > 500 ||
    !validDatabaseText(note)
      ? 'invalid'
      : after !== undefined && after < 0
        ? 'INVENTORY_INSUFFICIENT_STOCK'
        : base && after !== undefined && after < base.reserved
          ? 'INVENTORY_RESERVED_STOCK_CONFLICT'
          : after !== undefined && after > max
            ? 'INVENTORY_QUANTITY_LIMIT'
            : undefined
  const editable = state.kind === 'editing'
  const stale =
    state.kind === 'rejected' && state.error === 'INVENTORY_VERSION_CONFLICT'
  function resolve(receipt: Receipt) {
    setState({ kind: 'resolved', receipt })
    onResolved()
  }
  async function send(command: Command, retry = false) {
    if (busy.current) return
    busy.current = true
    setFailed(false)
    setState({ kind: 'pending', command })
    const signal = lifetime.current?.signal
    try {
      const result = await adjustInventory(shopId, skuId, command)
      if (!signal?.aborted && generation === getSessionGeneration())
        resolve(result)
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
        const c = state.command
        const r = await getInventoryAdjustment(shopId, c.adjustmentId, signal)
        if (!current()) return
        if (
          r.id === c.adjustmentId &&
          r.skuId === skuId.toLowerCase() &&
          r.versionAfter - 1 === c.expectedVersion &&
          r.delta === c.delta &&
          r.reason === c.reason &&
          r.note === c.note
        )
          resolve(r)
        else setState({ kind: 'rejected', error: 'INVENTORY_COMMAND_CONFLICT' })
      } else if (stale) {
        const latest = await getInventoryItem(shopId, skuId, signal)
        if (current()) setState({ ...state, latest })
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
  const receipt = state.kind === 'resolved' ? state.receipt : undefined

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) close()
      }}
    >
      <SheetContent
        className="overflow-y-auto p-5 [overflow-wrap:anywhere] data-[side=right]:w-full max-[761px]:max-w-full! data-[side=right]:sm:max-w-[37.5rem]"
        closeLabel={t('dialog.close')}
      >
        <SheetTitle className="pr-8 text-[1.3125rem] font-semibold">
          {t('adjust')}
        </SheetTitle>
        <SheetDescription>
          {base ? base.productName + ' · ' + base.skuCode : skuId}
        </SheetDescription>
        {receipt ? (
          <div className="grid gap-3" role="status">
            <h3 className="font-semibold">{t('dialog.saved')}</h3>
            <p className="text-lg tabular-nums">
              {receipt.quantityBefore} → {signed(receipt.delta)} →{' '}
              {receipt.quantityAfter}
            </p>
            <p>
              {t('version')} {receipt.versionAfter} ·{' '}
              {t('reason.' + receipt.reason)}
            </p>
            <p>{receipt.note}</p>
            <p>
              {t('actor')} · {receipt.createdBy}
            </p>
            <time>
              {new Date(receipt.createdAt).toLocaleString(i18n.language)}
            </time>
            <p>{receipt.id}</p>
            <Button onClick={onClose}>{t('dialog.close')}</Button>
          </div>
        ) : (
          <form
            className="grid min-w-0 gap-4"
            onSubmit={(e) => {
              e.preventDefault()
              if (!editable || problem || (opening && !counted) || busy.current)
                return
              void send({
                adjustmentId: crypto.randomUUID(),
                expectedVersion,
                reason,
                delta,
                note: normalized || null,
              })
            }}
          >
            <fieldset disabled={!editable} className="grid min-w-0 gap-4">
              {base ? (
                <p>
                  {t('version')} {base.version}{' '}
                  {base.version === 0 && ' · ' + t('opening')}
                </p>
              ) : (
                <label>
                  {t('version')}
                  <input
                    className={field}
                    inputMode="numeric"
                    value={version}
                    onChange={(e) => {
                      setVersion(e.target.value)
                      setCounted(false)
                    }}
                  />
                </label>
              )}
              <div className="flex flex-wrap gap-4">
                {[true, false].map((up) => (
                  <label
                    key={String(up)}
                    className="flex min-h-10 items-center gap-2"
                  >
                    <input
                      type="radio"
                      name="direction"
                      checked={up === increase}
                      onChange={() => {
                        setIncrease(up)
                        setReason('CORRECTION')
                        setCounted(false)
                      }}
                    />
                    {t(up ? 'dialog.increase' : 'dialog.decrease')}
                  </label>
                ))}
              </div>
              <label>
                {t('dialog.amount')}
                <input
                  className={field}
                  inputMode="numeric"
                  value={amount}
                  onChange={(e) => {
                    setAmount(e.target.value)
                    setCounted(false)
                  }}
                />
              </label>
              <div>
                <label htmlFor="inventory-reason">{t('reasonLabel')}</label>
                <SelectField
                  id="inventory-reason"
                  disabled={!editable}
                  value={reason}
                  options={Object.values(InventoryReason)
                    .filter(
                      (r) =>
                        r === 'CORRECTION' || (r === 'RESTOCK') === increase,
                    )
                    .map((value) => ({ value, label: t('reason.' + value) }))}
                  onValueChange={(r) => {
                    setReason(r as InventoryReason)
                    setCounted(false)
                  }}
                />
              </div>
              {opening && (
                <label className="flex items-start gap-2">
                  <input
                    type="checkbox"
                    className="mt-1"
                    checked={counted}
                    onChange={(e) => setCounted(e.target.checked)}
                  />
                  {t('dialog.zero')}
                </label>
              )}
              <label>
                {t('note')}
                <textarea
                  rows={3}
                  className={field}
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  aria-invalid={length > 500}
                />
                <span className="block text-right text-xs">{length}/500</span>
              </label>
            </fieldset>
            <dl
              className="flex flex-wrap justify-between gap-3 rounded-md bg-muted p-4 tabular-nums"
              aria-live="polite"
            >
              {(
                [
                  ['before', base?.onHand],
                  ['delta', Number.isNaN(delta) ? '—' : signed(delta)],
                  ['after', after],
                ] as const
              ).map(
                ([key, value]) =>
                  value !== undefined && (
                    <div key={key}>
                      <dt className="text-muted-foreground">{t(key)}</dt>
                      <dd className="text-lg font-semibold">
                        {Number.isNaN(value) ? '—' : value}
                      </dd>
                    </div>
                  ),
              )}
            </dl>
            <div role="status" className="grid gap-2">
              {editable && problem && (amount || length > 500) && (
                <p className="text-destructive">{t('dialog.' + problem)}</p>
              )}
              {state.kind === 'pending' && t('dialog.pending')}
              {state.kind === 'uncertain' && (
                <>
                  <p>{t('dialog.uncertain')}</p>
                  <p>{state.command.adjustmentId}</p>
                </>
              )}
              {state.kind === 'rejected' && (
                <>
                  <p>{t('dialog.' + state.error)}</p>
                  {state.latest && (
                    <p>
                      {t('dialog.latest', {
                        quantity: state.latest.onHand,
                        version: state.latest.version,
                      })}
                    </p>
                  )}
                </>
              )}
              {failed && t('dialog.failed')}
            </div>
            <div className="flex flex-wrap justify-end gap-2 border-t pt-4">
              <Button type="button" variant="outline" onClick={close}>
                {t('dialog.cancel')}
              </Button>
              {editable && (
                <Button
                  type="submit"
                  disabled={!!problem || (opening && !counted)}
                >
                  {t('dialog.confirm')}
                </Button>
              )}
              {state.kind === 'uncertain' && (
                <>
                  {base && (
                    <Button
                      type="button"
                      variant="outline"
                      disabled={checking}
                      onClick={() => void check()}
                    >
                      {t('dialog.check')}
                    </Button>
                  )}
                  <Button
                    type="button"
                    disabled={checking}
                    onClick={() => void send(state.command, true)}
                  >
                    {t('dialog.retry')}
                  </Button>
                </>
              )}
              {state.kind === 'rejected' &&
                state.error !== 'denied' &&
                (stale && base && !state.latest ? (
                  <Button
                    type="button"
                    disabled={checking}
                    onClick={() => void check()}
                  >
                    {t('dialog.load')}
                  </Button>
                ) : (
                  <Button
                    type="button"
                    onClick={() => {
                      if (state.latest) setBase(state.latest)
                      if (stale && !base) setVersion('')
                      setCounted(false)
                      setFailed(false)
                      setState({ kind: 'editing' })
                    }}
                  >
                    {t(stale ? 'dialog.review' : 'dialog.edit')}
                  </Button>
                ))}
            </div>
          </form>
        )}
      </SheetContent>
    </Sheet>
  )
}

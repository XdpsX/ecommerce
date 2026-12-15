import {
  administratorDetailOptions,
  administratorListOptions,
  shopApi,
  shopKeys,
} from '../api/shops'
import {
  changeShopName,
  changeShopSlug,
  createShopBody,
  initialShopDraft,
  regenerateShopSlug,
  type ShopDraft,
  updateShopBody,
  validShopSlug,
} from '../model/shopDraft'
import { useSession } from '@/features/auth/session'
import { ApiError } from '@/shared/api/client'
import type { CreateShop, Shop } from '@/shared/api/generated/model'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import {
  codePointLength,
  DESCRIPTION_MAX_CODE_POINTS,
  limitCodePoints,
} from '@/shared/lib/unicode'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { X } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'

const inputClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-2.5 py-2 text-sm text-foreground focus-visible:border-ring focus-visible:outline-3 focus-visible:outline-ring/30 focus-visible:outline-offset-1 disabled:cursor-not-allowed disabled:bg-muted'
type Recovery = 'conflict' | 'uncertain'

function errorKey(error: unknown) {
  if (!(error instanceof ApiError)) return 'errors.request'
  if (error.status === 401) return 'errors.sessionExpired'
  if (error.status === 403) return 'errors.forbidden'
  if (error.status === 0) return 'errors.uncertain'
  if (error.code.startsWith('SHOP_')) return `errors.${error.code}`

  return 'errors.request'
}

function isAmbiguousWriteFailure(error: unknown) {
  if (!(error instanceof ApiError)) return true
  if (error.status === 0 || [408, 425, 502, 504].includes(error.status))
    return true
  if (
    error.status === 503 &&
    error.code === 'SHOP_OWNER_VERIFICATION_UNAVAILABLE'
  )
    return false

  return error.status >= 500
}

function displayValues(shop: Shop | undefined) {
  return shop
    ? {
        name: shop.name,
        slug: shop.slug,
        description: shop.description ?? '',
        visibility: shop.visibility,
      }
    : { name: '', slug: '', description: '', visibility: 'PRIVATE' }
}

export function ShopEditorDialog({
  shop,
  onClose,
  onSaved,
}: {
  shop?: Shop | undefined
  onClose: () => void
  onSaved: () => void
}) {
  const { t } = useTranslation('shops')
  const { subject } = useSession()
  const queryClient = useQueryClient()
  const dialog = useRef<HTMLDialogElement>(null)
  const [initialSubject] = useState(subject)
  const [draft, setDraft] = useState(() => initialShopDraft(shop))
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [recovery, setRecovery] = useState<Recovery>()
  const [latest, setLatest] = useState<Shop>()
  const [candidates, setCandidates] = useState<Shop[]>([])
  const [retryVersion, setRetryVersion] = useState<number>()
  const [explicitRetryApproved, setExplicitRetryApproved] = useState(false)
  const [reconciliationComplete, setReconciliationComplete] = useState(false)
  const [recoveryEditing, setRecoveryEditing] = useState(false)
  const [createRecovery, setCreateRecovery] = useState<CreateShop>()
  const [ownerPage, setOwnerPage] = useState(0)
  const sessionChanged = initialSubject !== subject

  const ownerList = useQuery(
    administratorListOptions(subject, { page: ownerPage, size: 20 }),
  )
  const ownerDetail = useQuery(
    administratorDetailOptions(subject, draft.ownerId || undefined),
  )
  const selectedOwnerEligible =
    !shop &&
    ownerDetail.data?.id === draft.ownerId &&
    ownerDetail.data.enabled &&
    ownerDetail.data.roleCodes.includes('SHOP_OWNER')
  const dirty = JSON.stringify(draft) !== JSON.stringify(initialShopDraft(shop))
  const hasUnsavedWork = dirty || pending || Boolean(recovery)
  const fieldsDisabled =
    pending || sessionChanged || (Boolean(recovery) && !recoveryEditing)

  const changeDraft = (change: (currentDraft: ShopDraft) => ShopDraft) => {
    setDraft(change)
    setExplicitRetryApproved(false)
    setRetryVersion(undefined)
    if (createRecovery) setReconciliationComplete(false)
  }

  useEffect(() => {
    const current = dialog.current
    if (!current) return
    current.showModal()

    return () => {
      if (current.open) current.close()
    }
  }, [])

  const discardAllowed = useCallback(() => {
    if (!hasUnsavedWork) return true

    return window.confirm(
      t(
        recovery
          ? 'form.discardRecovery'
          : pending
            ? 'form.pendingLeave'
            : 'form.discardConfirm',
      ),
    )
  }, [hasUnsavedWork, pending, recovery, t])

  useBlocker({
    shouldBlockFn: () => !discardAllowed(),
    enableBeforeUnload: false,
  })
  useEffect(() => {
    if (!hasUnsavedWork) return

    return registerNavigationGuard(discardAllowed)
  }, [discardAllowed, hasUnsavedWork])
  useEffect(() => {
    if (!hasUnsavedWork) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [hasUnsavedWork])

  const reconcile = async () => {
    setError('')
    setReconciliationComplete(false)
    if (!shop) {
      if (!createRecovery) return
      try {
        const result = await shopApi.list({
          page: 0,
          size: 100,
          q: createRecovery.slug,
          sortBy: 'name',
          sortDirection: 'asc',
        })
        setCandidates(result.content)
        setRecovery('uncertain')
        setReconciliationComplete(true)
      } catch (cause) {
        setError(t(errorKey(cause)))
      }

      return
    }
    try {
      const current = await shopApi.get(shop.id)
      queryClient.setQueryData(shopKeys.detail(subject, shop.id), current)
      setLatest(current)
      setRecovery(recovery === 'uncertain' ? 'uncertain' : 'conflict')
      setRetryVersion(undefined)
      setExplicitRetryApproved(false)
      setReconciliationComplete(true)
    } catch (cause) {
      setError(t(errorKey(cause)))
    }
  }

  const submit = async (event: React.SyntheticEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError('')
    if (pending || sessionChanged) return
    const nameLength = [...draft.name.trim().normalize('NFC')].length
    if (nameLength < 1 || nameLength > 100) {
      setError(t('errors.nameLength'))

      return
    }
    if (!validShopSlug(draft.slug)) {
      setError(t('errors.slugInvalid'))

      return
    }
    if ([...draft.description.trim()].length > 4000) {
      setError(t('errors.descriptionLength'))

      return
    }
    if (!shop && !draft.ownerId) {
      setError(t('errors.ownerRequired'))

      return
    }
    if (!shop && (ownerDetail.isLoading || ownerDetail.isFetching)) {
      setError(t('errors.ownerChecking'))

      return
    }
    if (!shop && ownerDetail.isError) {
      setError(t('form.ownerDetailFailed'))

      return
    }
    if (!shop && !selectedOwnerEligible) {
      setError(t('errors.ownerRequired'))

      return
    }
    if (recovery && (!reconciliationComplete || !explicitRetryApproved)) {
      setError(t('errors.reviewRequired'))

      return
    }
    const createPayload = shop ? undefined : createShopBody(draft)
    setPending(true)
    try {
      if (shop) {
        const version = retryVersion ?? shop.version
        await shopApi.update(shop.id, updateShopBody(draft, version))
        await queryClient.invalidateQueries({ queryKey: shopKeys.all(subject) })
        await queryClient.invalidateQueries({
          queryKey: shopKeys.detail(subject, shop.id),
        })
      } else {
        await shopApi.create(createPayload!)
        await queryClient.invalidateQueries({ queryKey: shopKeys.all(subject) })
      }
      onSaved()
    } catch (cause) {
      if (
        cause instanceof ApiError &&
        cause.status === 409 &&
        shop &&
        cause.code === 'SHOP_VERSION_CONFLICT'
      ) {
        setRecovery('conflict')
        await reconcile()
      } else if (isAmbiguousWriteFailure(cause)) {
        if (createPayload) setCreateRecovery(createPayload)
        setRecovery('uncertain')
        setReconciliationComplete(false)
        setRecoveryEditing(false)
        setRetryVersion(undefined)
        setExplicitRetryApproved(false)
        setError(t('errors.uncertain'))
      } else {
        setError(t(errorKey(cause)))
      }
    } finally {
      setPending(false)
    }
  }

  const approveRetry = () => {
    if (shop && latest) {
      setRetryVersion(latest.version)
      setRecovery('conflict')
      setExplicitRetryApproved(true)
      setRecoveryEditing(true)

      return
    }
    if (
      reconciliationComplete &&
      window.confirm(t('form.explicitRetryConfirm'))
    ) {
      setExplicitRetryApproved(true)
      setRecoveryEditing(true)
    }
  }

  const close = () => {
    if (discardAllowed()) onClose()
  }
  const ownerOptions = [
    { value: '', label: t('form.selectOwner') },
    ...(ownerList.data?.items ?? []).map((account) => ({
      value: account.id,
      label: `${account.displayName} · ${account.username}${account.enabled ? '' : ' · disabled'}`,
    })),
  ]
  const ownerTotalPages = Math.max(
    1,
    Math.ceil((ownerList.data?.total ?? 0) / (ownerList.data?.size || 20)),
  )
  const original = displayValues(shop)
  const current = displayValues(latest)
  const reviewFields = ['name', 'slug', 'description', 'visibility'] as const
  const reviewValue = (field: (typeof reviewFields)[number], value: string) =>
    field === 'visibility'
      ? t(`values.${value}`)
      : value || t('form.emptyValue')

  const content = (
    <dialog
      ref={dialog}
      className="fixed inset-y-0 right-0 m-0 ml-auto h-full max-h-none w-full max-w-[37.5rem] overflow-y-auto border-0 bg-card p-0 text-foreground shadow-[var(--shadow-overlay)] backdrop:bg-[var(--modal-backdrop)] max-[760px]:max-w-full"
      aria-labelledby="shop-form-title"
      onCancel={(event) => {
        event.preventDefault()
        close()
      }}
    >
      <form
        className="flex min-h-full flex-col"
        onSubmit={(event) => void submit(event)}
      >
        <header className="sticky top-0 z-10 flex items-start justify-between gap-4 border-b border-border bg-card px-6 py-5">
          <div>
            <h2
              id="shop-form-title"
              className="m-0 text-xl font-semibold tracking-tight"
            >
              {t(shop ? 'form.editTitle' : 'form.createTitle')}
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {t(shop ? 'form.editDescription' : 'form.createDescription')}
            </p>
          </div>
          <Button
            type="button"
            variant="ghost"
            onClick={close}
            aria-label={t('actions.close')}
          >
            <X aria-hidden="true" />
          </Button>
        </header>
        <div className="grid flex-1 content-start gap-5 px-6 py-5">
          {sessionChanged && (
            <p
              className="rounded-md border border-destructive/40 p-3 text-sm text-destructive"
              role="alert"
            >
              {t('errors.sessionExpired')}
            </p>
          )}
          {error && (
            <p
              className="rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive"
              role="alert"
            >
              {error}
            </p>
          )}
          {recovery && (
            <section
              className="grid gap-3 rounded-md border border-border bg-muted/40 p-3"
              aria-live="polite"
            >
              <h3 className="m-0 text-sm font-semibold">
                {t('form.conflictTitle')}
              </h3>
              <p className="m-0 text-sm">
                {t(
                  recovery === 'uncertain'
                    ? shop
                      ? 'form.uncertainUpdate'
                      : 'form.uncertainCreate'
                    : 'form.conflictDescription',
                )}
              </p>
              {!shop && createRecovery && (
                <p className="m-0 text-sm font-medium">
                  {t('form.recoverySlug', { slug: createRecovery.slug })}
                </p>
              )}
              {shop && latest && (
                <dl className="grid gap-2 text-sm">
                  {reviewFields.map((field) => (
                    <div key={field}>
                      <dt className="font-medium">{t(`fields.${field}`)}</dt>
                      <dd className="m-0 grid gap-1 text-muted-foreground">
                        <span>
                          {t('form.baseValue', {
                            value: reviewValue(field, original[field]),
                          })}
                        </span>
                        <span>
                          {t('form.latestValue', {
                            value: reviewValue(field, current[field]),
                          })}
                        </span>
                        <span>
                          {t('form.draftValue', {
                            value: reviewValue(field, draft[field]),
                          })}
                        </span>
                      </dd>
                    </div>
                  ))}
                  <p className="m-0">
                    {t('form.versionChanged', {
                      version: latest.version,
                      name: latest.name,
                    })}
                  </p>
                </dl>
              )}
              {!shop && candidates.length > 0 && (
                <>
                  <p className="m-0 text-sm">
                    {t('form.candidateWarning', {
                      slug: createRecovery?.slug,
                    })}
                  </p>
                  <ul className="m-0 grid gap-1 pl-5">
                    {candidates.map((candidate) => (
                      <li key={candidate.id}>
                        {candidate.name} · {candidate.slug} ·{' '}
                        {candidate.ownerId}
                      </li>
                    ))}
                  </ul>
                </>
              )}
              {!shop && candidates.length === 0 && (
                <p className="m-0 text-sm text-muted-foreground">
                  {t('form.noCandidateProof')}
                </p>
              )}
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => void reconcile()}
                >
                  {t('actions.reconcile')}
                </Button>
                {(shop
                  ? Boolean(latest) && reconciliationComplete
                  : reconciliationComplete) && (
                  <Button
                    type="button"
                    variant="outline"
                    onClick={approveRetry}
                  >
                    {t(
                      shop && latest
                        ? 'actions.reviewSave'
                        : 'actions.reviewRetry',
                      { version: latest?.version },
                    )}
                  </Button>
                )}
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => {
                    setRecoveryEditing((editing) => !editing)
                    setExplicitRetryApproved(false)
                    setRetryVersion(undefined)
                  }}
                >
                  {t(
                    recoveryEditing
                      ? 'actions.reviewAgain'
                      : 'actions.continue',
                  )}
                </Button>
              </div>
            </section>
          )}
          {!shop && (
            <div className="grid gap-2">
              <label htmlFor="shop-owner" className="text-sm font-medium">
                {t('fields.owner')} <span aria-hidden="true">*</span>
              </label>
              <SelectField
                id="shop-owner"
                value={draft.ownerId}
                disabled={fieldsDisabled || ownerList.isError}
                portalContainer={dialog}
                options={ownerOptions}
                onValueChange={(ownerId) =>
                  changeDraft((currentDraft) => ({ ...currentDraft, ownerId }))
                }
              />
              {ownerList.isLoading && (
                <p role="status" className="m-0 text-xs text-muted-foreground">
                  {t('form.ownerLoading')}
                </p>
              )}
              {ownerList.isError && (
                <div className="flex items-center gap-2 text-xs text-destructive">
                  <span>{t('form.ownerLoadFailed')}</span>
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => void ownerList.refetch()}
                  >
                    {t('actions.retry')}
                  </Button>
                </div>
              )}
              {!ownerList.isError && (
                <div
                  role="group"
                  aria-label={t('form.ownerPagination')}
                  className="flex flex-wrap items-center gap-2"
                >
                  <Button
                    type="button"
                    variant="outline"
                    disabled={ownerPage === 0 || ownerList.isFetching}
                    onClick={() =>
                      setOwnerPage((page) => Math.max(0, page - 1))
                    }
                  >
                    {t('actions.previous')}
                  </Button>
                  <span
                    aria-live="polite"
                    className="text-xs text-muted-foreground"
                  >
                    {t('form.ownerPageSummary', {
                      page: ownerPage + 1,
                      pages: ownerTotalPages,
                      total: ownerList.data?.total ?? 0,
                    })}
                  </span>
                  <Button
                    type="button"
                    variant="outline"
                    disabled={
                      ownerPage + 1 >= ownerTotalPages || ownerList.isFetching
                    }
                    onClick={() => setOwnerPage((page) => page + 1)}
                  >
                    {t('actions.next')}
                  </Button>
                </div>
              )}
              <p className="m-0 text-xs text-muted-foreground">
                {t('form.ownerHelp')}
              </p>
              {draft.ownerId && ownerDetail.isLoading && (
                <p role="status" className="m-0 text-xs text-muted-foreground">
                  {t('form.ownerDetailLoading')}
                </p>
              )}
              {draft.ownerId && ownerDetail.isError && (
                <div className="flex items-center gap-2 text-xs text-destructive">
                  <span>{t('form.ownerDetailFailed')}</span>
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => void ownerDetail.refetch()}
                  >
                    {t('actions.retry')}
                  </Button>
                </div>
              )}
              {draft.ownerId && ownerDetail.data && (
                <p
                  role={selectedOwnerEligible ? 'status' : 'alert'}
                  className={`m-0 text-xs ${selectedOwnerEligible ? 'text-muted-foreground' : 'text-destructive'}`}
                >
                  {selectedOwnerEligible
                    ? t('form.ownerEligible')
                    : t('form.ownerIneligible')}
                </p>
              )}
            </div>
          )}
          <div className="grid gap-2">
            <label htmlFor="shop-name" className="text-sm font-medium">
              {t('fields.name')} <span aria-hidden="true">*</span>
            </label>
            <input
              id="shop-name"
              className={inputClass}
              value={draft.name}
              maxLength={200}
              disabled={fieldsDisabled}
              onChange={(event) =>
                changeDraft((currentDraft) =>
                  changeShopName(currentDraft, event.target.value),
                )
              }
              aria-describedby="shop-name-help"
            />
            <p
              id="shop-name-help"
              className="m-0 text-xs text-muted-foreground"
            >
              {t('form.nameHelp')}
            </p>
          </div>
          <div className="grid gap-2">
            <label htmlFor="shop-slug" className="text-sm font-medium">
              {t('fields.slug')} <span aria-hidden="true">*</span>
            </label>
            <input
              id="shop-slug"
              className={inputClass}
              value={draft.slug}
              maxLength={100}
              disabled={fieldsDisabled}
              onChange={(event) =>
                changeDraft((currentDraft) =>
                  changeShopSlug(currentDraft, event.target.value),
                )
              }
              aria-describedby="shop-slug-help"
            />
            <p
              id="shop-slug-help"
              className="m-0 text-xs text-muted-foreground"
            >
              {t('form.slugHelp')}
            </p>
            {!draft.slug && !draft.slugEdited && (
              <p className="m-0 text-xs text-muted-foreground">
                {t('form.slugManualRequired')}
              </p>
            )}
            <Button
              type="button"
              variant="outline"
              className="w-fit"
              disabled={fieldsDisabled || !draft.name.trim()}
              onClick={() =>
                changeDraft((currentDraft) => regenerateShopSlug(currentDraft))
              }
            >
              {t('actions.regenerateSlug')}
            </Button>
          </div>
          <div className="grid gap-2">
            <label htmlFor="shop-description" className="text-sm font-medium">
              {t('fields.description')}
            </label>
            <textarea
              id="shop-description"
              className={`${inputClass} min-h-28 resize-y`}
              value={draft.description}
              disabled={fieldsDisabled}
              onChange={(event) =>
                changeDraft((currentDraft) => ({
                  ...currentDraft,
                  description: limitCodePoints(
                    event.target.value,
                    DESCRIPTION_MAX_CODE_POINTS,
                  ),
                }))
              }
              aria-describedby="shop-description-count"
            />
            <p
              id="shop-description-count"
              className="m-0 text-right text-xs text-muted-foreground tabular-nums"
              aria-live="polite"
            >
              {t('form.descriptionCount', {
                count: codePointLength(draft.description),
                max: DESCRIPTION_MAX_CODE_POINTS,
              })}
            </p>
          </div>
          {shop ? (
            <div className="grid gap-2">
              <label htmlFor="shop-visibility" className="text-sm font-medium">
                {t('fields.visibility')}
              </label>
              <SelectField
                id="shop-visibility"
                value={draft.visibility}
                disabled={fieldsDisabled}
                portalContainer={dialog}
                options={[
                  { value: 'PRIVATE', label: t('values.PRIVATE') },
                  { value: 'PUBLIC', label: t('values.PUBLIC') },
                ]}
                onValueChange={(visibility) =>
                  changeDraft((currentDraft) => ({
                    ...currentDraft,
                    visibility: visibility as ShopDraft['visibility'],
                  }))
                }
              />
              <p className="m-0 text-xs text-muted-foreground">
                {t('form.visibilityHelp')}
              </p>
            </div>
          ) : (
            <div className="grid gap-1">
              <span className="text-sm font-medium">
                {t('fields.currency')}
              </span>
              <span className="text-sm text-muted-foreground">
                {t('form.currencyValue')}
              </span>
              <span className="text-xs text-muted-foreground">
                {t('form.pendingCreated')}
              </span>
            </div>
          )}
        </div>
        <footer className="sticky bottom-0 flex justify-end gap-3 border-t border-border bg-card px-6 py-4">
          <Button type="button" variant="outline" onClick={close}>
            {t('actions.cancel')}
          </Button>
          <Button
            type="submit"
            disabled={
              pending ||
              sessionChanged ||
              fieldsDisabled ||
              (Boolean(recovery) &&
                (!reconciliationComplete || !explicitRetryApproved)) ||
              (!shop && !selectedOwnerEligible)
            }
          >
            {pending ? t('actions.saving') : t('actions.save')}
          </Button>
        </footer>
      </form>
    </dialog>
  )

  return createPortal(content, document.body)
}

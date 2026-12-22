import { brandApi, invalidateBrands } from '../api/brands'
import {
  BRAND_DESCRIPTION_MAX_LENGTH,
  brandDescriptionLength,
  type BrandDraft,
  createBrandBody,
  initialBrandDraft,
  limitBrandDescription,
  normalizedNameLength,
  updateBrandBody,
  validBrandSlug,
} from '../model/brandDraft'
import { useSession } from '@/features/auth'
import { type MediaImageCopy, MediaImageField } from '@/features/media'
import { ApiError } from '@/shared/api/client'
import type { Brand } from '@/shared/api/generated/model'
import { FieldLabel } from '@/shared/components/forms/FieldLabel'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { X } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

const inputClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-2.5 py-2 text-sm text-foreground focus-visible:border-ring focus-visible:outline-3 focus-visible:outline-ring/30 focus-visible:outline-offset-1 disabled:cursor-not-allowed disabled:bg-muted'
type Recovery = 'conflict' | 'uncertain' | 'missing'

function apiErrorKey(error: unknown) {
  if (!(error instanceof ApiError)) return 'errors.request'
  if (error.status === 403) return 'errors.forbidden'
  if (error.status === 401) return 'errors.sessionExpired'
  if (error.code === 'BRAND_NAME_CONFLICT') return 'errors.BRAND_NAME_CONFLICT'
  if (error.code === 'BRAND_SLUG_CONFLICT') return 'errors.BRAND_SLUG_CONFLICT'
  if (error.code === 'BRAND_VERSION_CONFLICT')
    return 'errors.BRAND_VERSION_CONFLICT'
  if (error.code === 'BRAND_IN_USE') return 'errors.BRAND_IN_USE'
  if (error.code === 'BRAND_NOT_FOUND') return 'errors.BRAND_NOT_FOUND'
  if (error.status === 0) return 'errors.uncertain'

  return 'errors.request'
}

function values(brand: Brand | undefined) {
  return brand
    ? {
        name: brand.name,
        slug: brand.slug,
        description: brand.description ?? '',
        status: brand.status,
        visibility: brand.visibility,
        // Keep the identity so concurrent logo replacements are visible in
        // the conflict comparison, even when both versions have a logo.
        logo: brand.logoAssetId ?? '',
      }
    : {
        name: '',
        slug: '',
        description: '',
        status: 'INACTIVE',
        visibility: 'PRIVATE',
        logo: '',
      }
}

export function BrandFormDialog({
  brand,
  onClose,
  onSaved,
}: {
  brand?: Brand
  onClose: () => void
  onSaved: () => void
}) {
  const { t, i18n } = useTranslation('brands')
  const { subject, displayName } = useSession()
  const queryClient = useQueryClient()
  const [dialogElement, setDialogElement] = useState<HTMLDialogElement | null>(
    null,
  )
  const nameInput = useRef<HTMLInputElement>(null)
  const pointerStartedInside = useRef(false)
  const generation = useRef(0)
  const mounted = useRef(false)
  const previousFocus = useRef(document.activeElement as HTMLElement | null)
  const baseRef = useRef(brand)
  const [base, setBase] = useState(brand)
  const [draft, setDraft] = useState<BrandDraft>(() => initialBrandDraft(brand))
  const [baseline, setBaseline] = useState(() =>
    JSON.stringify(initialBrandDraft(brand)),
  )
  const [suggestionMode, setSuggestionMode] = useState(!brand)
  const [manualSlug, setManualSlug] = useState(Boolean(brand))
  const [suggestionPending, setSuggestionPending] = useState(false)
  const [suggestionError, setSuggestionError] = useState(false)
  const [pending, setPending] = useState(false)
  const [uploadPending, setUploadPending] = useState(false)
  const [uploadRecovery, setUploadRecovery] = useState(false)
  const [imageWorkflowGeneration, setImageWorkflowGeneration] = useState(0)
  const [error, setError] = useState('')
  const [recovery, setRecovery] = useState<Recovery>()
  const [latest, setLatest] = useState<Brand>()
  const [submitted, setSubmitted] = useState<{
    draft: BrandDraft
    body?:
      ReturnType<typeof updateBrandBody> | ReturnType<typeof createBrandBody>
  }>()
  const [candidates, setCandidates] = useState<Brand[]>([])
  const dirty = JSON.stringify(draft) !== baseline
  const hasUnsavedWork =
    dirty || uploadPending || uploadRecovery || pending || Boolean(recovery)
  const baseVersion = base?.version
  const canEditConflict = recovery === 'conflict' && Boolean(latest)
  const fieldsDisabled = pending || (Boolean(recovery) && !canEditConflict)

  useEffect(() => {
    mounted.current = true

    return () => {
      mounted.current = false
    }
  }, [])

  const discardAllowed = useCallback(() => {
    if (!hasUnsavedWork) return true

    return window.confirm(
      recovery
        ? t('form.discardRecovery')
        : pending
          ? t('form.pendingLeave')
          : t('form.discardConfirm'),
    )
  }, [hasUnsavedWork, pending, recovery, t])

  useBlocker({
    shouldBlockFn: () => !discardAllowed(),
    enableBeforeUnload: false,
  })
  useEffect(() => {
    if (!hasUnsavedWork) return

    return registerNavigationGuard(discardAllowed)
  }, [hasUnsavedWork, discardAllowed])
  useEffect(() => {
    if (!hasUnsavedWork) return
    const handler = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', handler)

    return () => window.removeEventListener('beforeunload', handler)
  }, [hasUnsavedWork])

  useEffect(() => {
    const el = dialogElement
    if (!el) return
    const opener = previousFocus.current
    el.showModal()
    nameInput.current?.focus()

    return () => {
      el.close()
      opener?.focus()
    }
  }, [dialogElement])

  useEffect(() => {
    if (
      !suggestionMode ||
      brand ||
      pending ||
      recovery ||
      normalizedNameLength(draft.name) === 0 ||
      draft.slug.trim()
    )
      return
    const token = ++generation.current
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      setSuggestionPending(true)
      void brandApi
        .suggest(draft.name.trim().normalize('NFC'), controller.signal)
        .then(({ slug }) => {
          if (
            token === generation.current &&
            !controller.signal.aborted &&
            suggestionMode
          )
            setDraft((current) =>
              current.slug.trim() ? current : { ...current, slug },
            )
          setSuggestionError(false)
        })
        .catch(() => {
          if (token === generation.current && !controller.signal.aborted)
            setSuggestionError(true)
        })
        .finally(() => {
          if (token === generation.current) setSuggestionPending(false)
        })
    }, 350)

    return () => {
      window.clearTimeout(timer)
      controller.abort()
    }
  }, [brand, draft.name, draft.slug, pending, recovery, suggestionMode])

  const requestSuggestion = async () => {
    if (pending || recovery || normalizedNameLength(draft.name) === 0) return
    const token = ++generation.current
    setSuggestionMode(true)
    setManualSlug(false)
    setSuggestionPending(true)
    setSuggestionError(false)
    try {
      const result = await brandApi.suggest(draft.name.trim().normalize('NFC'))
      if (token === generation.current && !pending && !recovery)
        setDraft((current) => ({ ...current, slug: result.slug }))
    } catch {
      if (token === generation.current) setSuggestionError(true)
    } finally {
      if (token === generation.current) setSuggestionPending(false)
    }
  }

  const updateDraft = (field: keyof BrandDraft, value: string) => {
    if (pending || (recovery && !canEditConflict)) return
    if (field === 'slug') {
      generation.current++
      setSuggestionMode(false)
      setManualSlug(true)
      setSuggestionPending(false)
      setSuggestionError(false)
    }
    setDraft((current) => ({
      ...current,
      [field]: value,
      ...(field === 'name' && !brand && !manualSlug ? { slug: '' } : {}),
    }))
    setError('')
  }

  const updateUpload = (isPending: boolean, canResume: boolean) => {
    setUploadPending(isPending)
    setUploadRecovery(canResume)
  }

  const validate = () => {
    if (
      normalizedNameLength(draft.name) < 1 ||
      normalizedNameLength(draft.name) > 100
    ) {
      setError(t('errors.nameLength'))
      nameInput.current?.focus()

      return false
    }
    if (draft.slug.trim() && !validBrandSlug(draft.slug.trim())) {
      setError(t('errors.slugInvalid'))
      document.getElementById('brand-slug')?.focus()

      return false
    }
    if (brand && !validBrandSlug(draft.slug.trim())) {
      setError(t('errors.slugRequired'))
      document.getElementById('brand-slug')?.focus()

      return false
    }
    if (
      brandDescriptionLength(draft.description) > BRAND_DESCRIPTION_MAX_LENGTH
    ) {
      setError(t('errors.descriptionLength'))
      document.getElementById('brand-description')?.focus()

      return false
    }
    if (draft.logoAction === 'SET' && !draft.logoAssetId) {
      setError(t('errors.logoNotReady'))

      return false
    }

    return true
  }

  const finishSuccess = async (id?: string) => {
    if (id) await invalidateBrands(queryClient, id)
    else await invalidateBrands(queryClient)
    if (!mounted.current) return
    toast.success(t(brand ? 'feedback.updated' : 'feedback.created'))
    onSaved()
  }

  const submit = async (
    expectedVersion = baseVersion,
    explicitLatest = false,
    onStarted?: () => void,
  ) => {
    if (pending || uploadPending || uploadRecovery || !validate()) return
    if ((recovery || latest) && !explicitLatest) return
    const snapshot = structuredClone(draft)
    const body = brand
      ? updateBrandBody(snapshot, expectedVersion ?? brand.version)
      : createBrandBody(snapshot)
    setSubmitted({ draft: snapshot, body })
    setPending(true)
    setError('')
    generation.current++
    onStarted?.()
    try {
      if (brand)
        await brandApi.update(
          brand.id,
          updateBrandBody(snapshot, expectedVersion ?? brand.version),
        )
      else await brandApi.create(createBrandBody(snapshot))
      await finishSuccess(brand?.id)
    } catch (cause) {
      if (cause instanceof ApiError && cause.code === 'BRAND_NOT_FOUND') {
        setRecovery('missing')
        setError(t('errors.BRAND_NOT_FOUND'))
        await invalidateBrands(queryClient, brand?.id)

        return
      }
      if (
        cause instanceof ApiError &&
        cause.code === 'BRAND_VERSION_CONFLICT' &&
        brand
      ) {
        setRecovery('conflict')
        try {
          const fresh = await brandApi.get(brand.id)
          setLatest(fresh)
        } catch {
          setError(t('errors.latestUnavailable'))
        }

        return
      }
      if (
        !(cause instanceof ApiError) ||
        cause.status === 0 ||
        cause.status >= 500
      )
        setRecovery('uncertain')
      setError(t(apiErrorKey(cause)))
      if (cause instanceof ApiError && cause.code === 'BRAND_NAME_CONFLICT')
        nameInput.current?.focus()
      if (cause instanceof ApiError && cause.code === 'BRAND_SLUG_CONFLICT')
        document.getElementById('brand-slug')?.focus()
    } finally {
      setPending(false)
    }
  }

  const reconcile = async () => {
    if (!brand) {
      const snapshotName = submitted?.draft.name.trim().normalize('NFC')
      if (!snapshotName) return
      try {
        const result = await brandApi.list({
          page: 0,
          size: 100,
          q: snapshotName,
          sortBy: 'name',
          sortDirection: 'asc',
        })
        const submittedSlug = submitted?.draft.slug.trim()
        const slugResults =
          submittedSlug && submittedSlug !== snapshotName
            ? await brandApi.list({
                page: 0,
                size: 100,
                q: submittedSlug,
                sortBy: 'name',
                sortDirection: 'asc',
              })
            : undefined
        setCandidates([
          ...new Map(
            [...result.content, ...(slugResults?.content ?? [])].map((item) => [
              item.id,
              item,
            ]),
          ).values(),
        ])
      } catch {
        setError(t('errors.reconcileUnavailable'))
      }

      return
    }
    try {
      setLatest(await brandApi.get(brand.id))
    } catch (cause) {
      setError(t(apiErrorKey(cause)))
    }
  }

  const startReviewedResubmission = async () => {
    if (!latest || pending || !validate()) return
    const reviewedBase = latest
    await submit(reviewedBase.version, true, () => {
      setBase(reviewedBase)
      baseRef.current = reviewedBase
      setLatest(undefined)
      setRecovery(undefined)
    })
  }

  const discardAndLoadLatest = () => {
    if (!latest) return
    generation.current++
    setDraft(initialBrandDraft(latest))
    setBaseline(JSON.stringify(initialBrandDraft(latest)))
    setBase(latest)
    baseRef.current = latest
    setImageWorkflowGeneration((value) => value + 1)
    setUploadPending(false)
    setUploadRecovery(false)
    setLatest(undefined)
    setRecovery(undefined)
    setSubmitted(undefined)
    setSuggestionMode(false)
    setError('')
  }

  const copy: MediaImageCopy = {
    title: t('logo.title'),
    optional: t('logo.optional'),
    helper: t('logo.helper'),
    previewAlt: t('logo.previewAlt'),
    placeholder: t('logo.placeholder'),
    noPreview: t('logo.noPreview'),
    unavailable: t('logo.unavailable'),
    chooseFile: t('logo.chooseFile'),
    upload: t('logo.upload'),
    replace: t('logo.replace'),
    remove: t('logo.remove'),
    keepCurrent: t('logo.keepCurrent'),
    cancelUpload: t('logo.cancelUpload'),
    unavailableForUpload: t('logo.unavailableForUpload'),
    compatibility: t('logo.compatibility'),
    direct: t('logo.direct'),
    compatibilityUnavailable: t('logo.compatibilityUnavailable'),
    clearFailedUpload: t('logo.clearFailedUpload'),
    phases: {
      preparing: t('logo.preparing'),
      uploading: t('logo.uploading'),
      verifying: t('logo.verifying'),
    },
    resumeVerification: t('logo.resumeVerification'),
    removalPending: t('logo.removalPending'),
    readyToSave: t('logo.readyToSave'),
    errors: Object.fromEntries(
      [
        'unsupportedFile',
        'fileTooLarge',
        'stillProcessing',
        'intentExpired',
        'invalidInstruction',
        'forbidden',
        'sessionExpired',
        'quota',
        'unavailable',
        'cancelled',
        'uploadFailed',
        'REJECTED',
        'EXPIRED',
        'UNAVAILABLE',
        'DELETED',
        'NOT_FOUND',
        'RETRYABLE',
        'INPUT_POLICY_REJECTED',
        'OUTPUT_LIMIT_EXCEEDED',
        'PROVIDER_IDENTITY_MISMATCH',
        'UNSUPPORTED_INPUT',
      ].map((key) => [key, t(`logo.errors.${key}`)]),
    ),
  }
  const baseValues = values(base)
  const latestValues = values(latest)
  const displayedBrand = latest ?? base ?? brand
  const auditActor = (actor: string) =>
    actor === subject && displayName
      ? displayName
      : actor || t('values.unknown')
  const draftValues = {
    ...draft,
    logo:
      draft.logoAction === 'KEEP'
        ? latestValues.logo
        : draft.logoAction === 'SET'
          ? (draft.logoAssetId ?? '')
          : '',
  }
  const changedFields =
    latest && base
      ? (
          [
            'name',
            'slug',
            'description',
            'status',
            'visibility',
            'logo',
          ] as const
        ).filter((field) => baseValues[field] !== latestValues[field])
      : []
  const overwrittenFields = latest
    ? (['name', 'slug', 'description', 'status', 'visibility'] as const).filter(
        (field) => draftValues[field] !== latestValues[field],
      )
    : []

  const close = useCallback(() => {
    if (discardAllowed()) onClose()
  }, [discardAllowed, onClose])
  useEffect(() => {
    const el = dialogElement
    if (!el) return
    const trackPointer = (event: PointerEvent) => {
      pointerStartedInside.current = event.target !== el
    }
    const closeOnBackdrop = (event: MouseEvent) => {
      const startedInside = pointerStartedInside.current
      pointerStartedInside.current = false
      if (event.target === el && !startedInside) void close()
    }
    const resetPointer = () => {
      pointerStartedInside.current = false
    }
    el.addEventListener('pointerdown', trackPointer)
    el.addEventListener('click', closeOnBackdrop)
    el.addEventListener('pointercancel', resetPointer)

    return () => {
      el.removeEventListener('pointerdown', trackPointer)
      el.removeEventListener('click', closeOnBackdrop)
      el.removeEventListener('pointercancel', resetPointer)
    }
  }, [close, dialogElement])
  const dialogNode = (
    <dialog
      ref={setDialogElement}
      className="fixed inset-y-0 right-0 m-0 ml-auto h-full max-h-none w-full max-w-[37.5rem] overflow-hidden border-l border-border bg-card p-0 text-foreground shadow-[var(--shadow-overlay)] backdrop:bg-[var(--modal-backdrop)] max-[760px]:max-w-full"
      aria-labelledby="brand-form-title"
      onCancel={(event) => {
        event.preventDefault()
        void close()
      }}
    >
      <form
        className="flex h-full min-h-0 flex-col"
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <header className="sticky top-0 z-10 flex items-start justify-between gap-4 border-b border-border bg-card px-6 py-5">
          <div>
            <h2
              id="brand-form-title"
              className="m-0 text-xl font-semibold tracking-tight"
            >
              {t(brand ? 'form.editTitle' : 'form.createTitle')}
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {t('form.description')}
            </p>
          </div>
          <Button
            type="button"
            variant="ghost"
            onClick={() => void close()}
            aria-label={t('actions.close')}
          >
            <X aria-hidden="true" />
          </Button>
        </header>
        <div className="grid min-h-0 flex-1 content-start gap-5 overflow-y-auto px-6 py-5">
          {error && (
            <p
              className="rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive"
              role="alert"
            >
              {error}
            </p>
          )}
          {brand &&
            latest &&
            recovery !== 'uncertain' &&
            recovery !== 'missing' && (
              <section
                className="grid gap-3 rounded-md border border-border bg-muted/40 p-3"
                aria-live="polite"
              >
                <h3 className="m-0 text-sm font-semibold">
                  {t('form.conflictTitle', { version: latest.version })}
                </h3>
                <p className="m-0 text-sm">{t('form.conflictDescription')}</p>
                <dl className="grid gap-2 text-sm">
                  {(
                    [
                      'name',
                      'slug',
                      'description',
                      'status',
                      'visibility',
                      'logo',
                    ] as const
                  ).map((field) => (
                    <div
                      key={field}
                      className="grid gap-1 border-t border-border pt-2"
                    >
                      <dt className="font-medium">{t(`fields.${field}`)}</dt>
                      <dd className="m-0 grid gap-1 text-muted-foreground">
                        <span>
                          {t('form.baseValue', {
                            value: String(
                              baseValues[field] || t('values.empty'),
                            ),
                          })}
                        </span>
                        <span>
                          {t('form.latestValue', {
                            value: String(
                              latestValues[field] || t('values.empty'),
                            ),
                          })}
                        </span>
                        <span>
                          {t('form.draftValue', {
                            value: String(
                              draftValues[field] || t('values.empty'),
                            ),
                          })}
                        </span>
                        {changedFields.includes(field) &&
                          field !== 'logo' &&
                          overwrittenFields.includes(field) && (
                            <strong className="font-medium text-destructive">
                              {t('form.overwriteWarning')}
                            </strong>
                          )}
                        {field === 'logo' &&
                          changedFields.includes('logo') &&
                          draft.logoAction !== 'KEEP' && (
                            <strong className="font-medium text-destructive">
                              {t('form.logoOverwriteWarning')}
                            </strong>
                          )}
                      </dd>
                    </div>
                  ))}
                </dl>
                <div className="flex flex-wrap gap-2">
                  <Button
                    type="button"
                    variant="outline"
                    onClick={discardAndLoadLatest}
                  >
                    {t('actions.discardLoadLatest')}
                  </Button>
                  <Button
                    type="button"
                    onClick={() => void startReviewedResubmission()}
                    disabled={pending || uploadPending || uploadRecovery}
                  >
                    {t('actions.reviewedSave', { version: latest.version })}
                  </Button>
                </div>
              </section>
            )}
          {recovery === 'uncertain' && (
            <section className="grid gap-2 rounded-md border border-border p-3">
              <p className="m-0 text-sm">
                {t(brand ? 'form.uncertainUpdate' : 'form.uncertainCreate')}
              </p>
              <Button
                type="button"
                variant="outline"
                onClick={() => void reconcile()}
              >
                {t('actions.reconcile')}
              </Button>
              {brand && latest && (
                <div className="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-2">
                  <p className="m-0 text-sm">
                    {t('form.reconciledVersion', {
                      version: latest.version,
                      name: latest.name,
                    })}
                  </p>
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => setRecovery('conflict')}
                  >
                    {t('actions.reviewCurrent')}
                  </Button>
                </div>
              )}
              {candidates.length > 0 && (
                <>
                  <p className="m-0 text-sm font-medium">
                    {t('form.candidatesNotProof')}
                  </p>
                  <ul className="m-0 grid gap-1 pl-5">
                    {candidates.map((item) => (
                      <li key={item.id}>
                        {item.name} · {item.slug}
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </section>
          )}
          {recovery === 'missing' && (
            <section className="rounded-md border border-border p-3 text-sm">
              {t('form.removed')}
            </section>
          )}
          <div className="grid gap-2">
            <FieldLabel
              htmlFor="brand-name"
              label={t('fields.name')}
              required
            />
            <input
              ref={nameInput}
              id="brand-name"
              className={inputClass}
              value={draft.name}
              maxLength={200}
              disabled={fieldsDisabled}
              onChange={(event) => updateDraft('name', event.target.value)}
              aria-describedby="brand-name-help"
            />
            <p
              id="brand-name-help"
              className="m-0 text-xs text-muted-foreground"
            >
              {t('form.nameHelp', { count: normalizedNameLength(draft.name) })}
            </p>
          </div>
          <div className="grid gap-2">
            <FieldLabel
              htmlFor="brand-slug"
              label={t('fields.slug')}
              required={Boolean(brand)}
            />
            <input
              id="brand-slug"
              className={inputClass}
              value={draft.slug}
              maxLength={100}
              disabled={fieldsDisabled}
              onChange={(event) => updateDraft('slug', event.target.value)}
              aria-describedby="brand-slug-help"
            />
            <p
              id="brand-slug-help"
              className="m-0 text-xs text-muted-foreground"
            >
              {t(brand ? 'form.editSlugHelp' : 'form.createSlugHelp')}
            </p>
            {suggestionPending && (
              <p className="m-0 text-xs text-muted-foreground" role="status">
                {t('form.suggesting')}
              </p>
            )}
            {suggestionError && (
              <p className="m-0 text-xs text-muted-foreground" role="status">
                {t('form.suggestionUnavailable')}
              </p>
            )}
            <Button
              type="button"
              variant="outline"
              className="w-fit"
              disabled={pending || Boolean(recovery) || !draft.name.trim()}
              onClick={() => void requestSuggestion()}
            >
              {t('actions.regenerateSlug')}
            </Button>
          </div>
          <div className="grid gap-2">
            <FieldLabel
              htmlFor="brand-description"
              label={t('fields.description')}
            />
            <textarea
              id="brand-description"
              className={`${inputClass} min-h-28 resize-y`}
              value={draft.description}
              disabled={fieldsDisabled}
              aria-describedby="brand-description-count"
              onChange={(event) =>
                updateDraft(
                  'description',
                  limitBrandDescription(event.target.value),
                )
              }
            />
            <p
              id="brand-description-count"
              className="m-0 text-right text-xs text-muted-foreground tabular-nums"
              aria-live="polite"
            >
              {t('form.descriptionCount', {
                count: brandDescriptionLength(draft.description),
                max: BRAND_DESCRIPTION_MAX_LENGTH,
              })}
            </p>
          </div>
          <div className="grid gap-2">
            <FieldLabel
              htmlFor="brand-status"
              label={t('fields.status')}
              required
              help={{
                ariaLabel: t('form.statusHelpLabel'),
                text: t('form.statusHelp'),
                portalContainer: dialogElement,
              }}
            />
            <SelectField
              id="brand-status"
              value={draft.status}
              disabled={fieldsDisabled}
              portalContainer={dialogElement}
              options={[
                { value: 'INACTIVE', label: t('values.INACTIVE') },
                { value: 'ACTIVE', label: t('values.ACTIVE') },
              ]}
              onValueChange={(value) => updateDraft('status', value)}
            />
          </div>
          <div className="grid gap-2">
            <FieldLabel
              htmlFor="brand-visibility"
              label={t('fields.visibility')}
              required
              help={{
                ariaLabel: t('form.visibilityHelpLabel'),
                text: t('form.visibilityHelp'),
                portalContainer: dialogElement,
              }}
            />
            <SelectField
              id="brand-visibility"
              value={draft.visibility}
              disabled={fieldsDisabled}
              portalContainer={dialogElement}
              options={[
                { value: 'PRIVATE', label: t('values.PRIVATE') },
                { value: 'PUBLIC', label: t('values.PUBLIC') },
              ]}
              onValueChange={(value) => updateDraft('visibility', value)}
            />
            <p className="m-0 text-xs text-muted-foreground">
              {t('form.effectiveVisibility')}
            </p>
          </div>
          <MediaImageField
            key={imageWorkflowGeneration}
            id="brand-logo"
            copy={copy}
            fit="contain"
            disabled={pending || (Boolean(recovery) && !canEditConflict)}
            savedAssetId={displayedBrand?.logoAssetId}
            savedImage={displayedBrand?.logo}
            action={draft.logoAction}
            selectedAssetId={draft.logoAssetId}
            onWorkflowChange={updateUpload}
            onSet={(id) =>
              setDraft((current) => ({
                ...current,
                logoAction: 'SET',
                logoAssetId: id,
              }))
            }
            onRemove={() =>
              setDraft((current) => ({
                ...current,
                logoAction: 'REMOVE',
                logoAssetId: undefined,
              }))
            }
            onKeep={() =>
              setDraft((current) => ({
                ...current,
                logoAction: 'KEEP',
                logoAssetId: undefined,
              }))
            }
          />
          {displayedBrand && (
            <section className="grid gap-2 border-t border-border pt-4 text-sm">
              <h3 className="m-0 font-semibold">{t('form.audit')}</h3>
              <p className="m-0 text-muted-foreground">{t('form.auditNote')}</p>
              <p className="m-0">
                {t('form.createdBy')}: {auditActor(displayedBrand.createdBy)} ·{' '}
                {new Date(displayedBrand.createdAt).toLocaleString(
                  i18n.language,
                )}
              </p>
              <p className="m-0">
                {t('form.updatedBy')}: {auditActor(displayedBrand.updatedBy)} ·{' '}
                {new Date(displayedBrand.updatedAt).toLocaleString(
                  i18n.language,
                )}
              </p>
            </section>
          )}
        </div>
        <footer className="sticky bottom-0 flex justify-end gap-3 border-t border-border bg-card px-6 py-4">
          <Button type="button" variant="outline" onClick={() => void close()}>
            {t('actions.cancel')}
          </Button>
          {recovery && recovery !== 'missing' && (
            <Button
              type="button"
              variant="outline"
              onClick={() => {
                setRecovery(undefined)
                setError('')
              }}
            >
              {t('actions.continueEditing')}
            </Button>
          )}
          <Button
            type="submit"
            disabled={
              pending ||
              uploadPending ||
              uploadRecovery ||
              Boolean(recovery) ||
              (brand ? baseVersion == null : false) ||
              Boolean(latest)
            }
          >
            {pending ? t('actions.saving') : t('actions.save')}
          </Button>
        </footer>
      </form>
    </dialog>
  )

  return createPortal(dialogNode, document.body)
}

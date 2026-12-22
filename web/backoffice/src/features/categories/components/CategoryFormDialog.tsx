import {
  type CategoryDraft,
  createCategoryBody,
  initialCategoryDraft,
  updateCategoryBody,
} from '../model/categoryDraft'
import { CategoryImageField } from './CategoryImageField'
import { CategoryParentPicker } from './CategoryParentPicker'
import { SessionState, useSession } from '@/features/auth'
import { ApiError } from '@/shared/api/client'
import {
  createCategory,
  getCategory,
  suggestCategorySlug,
  updateCategory,
} from '@/shared/api/generated/backoffice'
import type { Category, TreeNode } from '@/shared/api/generated/model'
import { FieldLabel } from '@/shared/components/forms/FieldLabel'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import {
  isUnloadApproved,
  registerNavigationGuard,
} from '@/shared/lib/navigationGuard'
import {
  codePointLength,
  DESCRIPTION_MAX_CODE_POINTS,
  limitCodePoints,
} from '@/shared/lib/unicode'
import { useBlocker } from '@tanstack/react-router'
import { X } from 'lucide-react'
import type { KeyboardEvent } from 'react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'

type CategoryFormDialogProps = {
  category?: Category
  nodes?: TreeNode[] | undefined
  maxDepth?: number | undefined
  initialParentId?: string
  onClose: () => void
  onSaved: () => void
}

const categoryControlClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-2.5 py-2 text-sm text-foreground focus-visible:border-ring focus-visible:outline-3 focus-visible:outline-ring/30 focus-visible:outline-offset-1 disabled:cursor-not-allowed disabled:border-border disabled:bg-muted disabled:text-muted-foreground disabled:opacity-100'
const categoryAlertClass =
  'rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive'

function errorMessage(error: unknown, t: (key: string) => string) {
  if (!(error instanceof ApiError)) return t('errors.request')
  if (error.status === 403) return t('errors.forbidden')
  if (error.status === 401) return t('errors.sessionExpired')
  if (error.code === 'CATEGORY_VERSION_CONFLICT')
    return t('errors.versionConflict')
  if (error.code === 'CATEGORY_DEPTH_EXCEEDED') return t('errors.depthExceeded')
  if (error.code === 'CATEGORY_SLUG_CONFLICT') return t('errors.slugConflict')
  if (error.status === 0) return t('errors.uncertain')

  return t('errors.request')
}

export function CategoryFormDialog({
  category,
  initialParentId,
  onClose,
  onSaved,
}: CategoryFormDialogProps) {
  const { subject, displayName, status } = useSession()
  const sessionUnavailable = status === 'unavailable'
  const { t, i18n } = useTranslation('categories')
  const dialog = useRef<HTMLDialogElement>(null)
  const discardDialog = useRef<HTMLDialogElement>(null)
  const nameInput = useRef<HTMLInputElement>(null)
  const slugInput = useRef<HTMLInputElement>(null)
  const parentTrigger = useRef<HTMLButtonElement>(null)
  const [draft, setDraft] = useState(() =>
    initialCategoryDraft(category, initialParentId),
  )
  const [baseCategory, setBaseCategory] = useState(category)
  const [baseline, setBaseline] = useState(() =>
    initialCategoryDraft(category, initialParentId),
  )
  const [slugEdited, setSlugEdited] = useState(Boolean(category))
  const [suggestionPending, setSuggestionPending] = useState(false)
  const [pending, setPending] = useState(false)
  const [imageWorkflow, setImageWorkflow] = useState({
    pending: false,
    recoveryAvailable: false,
  })
  const [imageWorkflowGeneration, setImageWorkflowGeneration] = useState(0)
  const [error, setError] = useState<string>()
  const [parentError, setParentError] = useState<string>()
  const [slugError, setSlugError] = useState<string>()
  const [latest, setLatest] = useState<Category>()
  const dirty = JSON.stringify(draft) !== JSON.stringify(baseline)
  const hasUnsavedWork =
    dirty || imageWorkflow.pending || imageWorkflow.recoveryAvailable
  const updateImageWorkflow = useCallback(
    (uploadPending: boolean, recoveryAvailable: boolean) => {
      setImageWorkflow((current) =>
        current.pending === uploadPending &&
        current.recoveryAvailable === recoveryAvailable
          ? current
          : { pending: uploadPending, recoveryAvailable },
      )
    },
    [],
  )
  const closeIntent = useRef({})
  const routeIntent = useRef({})
  const logoutIntent = useRef({})
  const activeDiscardIntent = useRef<
    | {
        owner: object
        promise: Promise<boolean>
        resolve: (confirmed: boolean) => void
      }
    | undefined
  >(undefined)
  const previousFocus = useRef<HTMLElement | null>(null)
  const keepEditingButton = useRef<HTMLButtonElement>(null)
  const backdropPointerDown = useRef(false)
  const [discardPrompt, setDiscardPrompt] = useState<
    'changes' | 'pending' | 'upload' | 'recovery'
  >()

  const requestExitConfirmation = useCallback(
    (owner: object): Promise<boolean | null> => {
      if (!hasUnsavedWork) return Promise.resolve(true)
      const active = activeDiscardIntent.current
      if (active) {
        return Promise.resolve(active.owner === owner ? active.promise : null)
      }

      previousFocus.current = document.activeElement as HTMLElement | null
      let resolvePromise!: (confirmed: boolean) => void
      const promise = new Promise<boolean>((resolve) => {
        resolvePromise = resolve
      })
      activeDiscardIntent.current = { owner, promise, resolve: resolvePromise }
      setDiscardPrompt(
        pending
          ? 'pending'
          : imageWorkflow.pending
            ? 'upload'
            : imageWorkflow.recoveryAvailable
              ? 'recovery'
              : 'changes',
      )

      return promise
    },
    [hasUnsavedWork, imageWorkflow, pending],
  )

  useBlocker({
    shouldBlockFn: async () => {
      if (!hasUnsavedWork) return false

      const confirmed = await requestExitConfirmation(routeIntent.current)

      return confirmed === null || !confirmed
    },
    enableBeforeUnload: false,
  })

  useEffect(() => {
    if (!hasUnsavedWork) return

    return registerNavigationGuard(async () => {
      const confirmed = await requestExitConfirmation(logoutIntent.current)

      return confirmed === true
    })
  }, [hasUnsavedWork, requestExitConfirmation])

  useEffect(() => {
    if (!hasUnsavedWork) return
    const warnBeforeUnload = (event: BeforeUnloadEvent) => {
      if (isUnloadApproved()) return
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', warnBeforeUnload)

    return () => window.removeEventListener('beforeunload', warnBeforeUnload)
  }, [hasUnsavedWork])

  useEffect(() => {
    const bodyOverflow = document.body.style.overflow
    const rootOverflow = document.documentElement.style.overflow
    document.body.style.overflow = 'hidden'
    document.documentElement.style.overflow = 'hidden'

    return () => {
      document.body.style.overflow = bodyOverflow
      document.documentElement.style.overflow = rootOverflow
    }
  }, [])

  useEffect(() => {
    if (!discardPrompt) return
    const element = discardDialog.current
    if (!element) return
    element.showModal()
    keepEditingButton.current?.focus()
    const onPointerDown = (event: PointerEvent) => {
      backdropPointerDown.current = event.target === element
    }
    const onPointerUp = (event: PointerEvent) => {
      if (event.target !== element) backdropPointerDown.current = false
    }
    const onPointerCancel = () => {
      backdropPointerDown.current = false
    }
    const onClick = (event: MouseEvent) => {
      if (event.target === element && backdropPointerDown.current)
        settleDiscardConfirmation(false)
      backdropPointerDown.current = false
    }
    element.addEventListener('pointerdown', onPointerDown)
    element.addEventListener('pointerup', onPointerUp)
    element.addEventListener('pointercancel', onPointerCancel)
    element.addEventListener('click', onClick)

    return () => {
      element.removeEventListener('pointerdown', onPointerDown)
      element.removeEventListener('pointerup', onPointerUp)
      element.removeEventListener('pointercancel', onPointerCancel)
      element.removeEventListener('click', onClick)
      element.close()
    }
  }, [discardPrompt])

  useEffect(() => {
    if (slugError) slugInput.current?.focus()
    else if (parentError) parentTrigger.current?.focus()
  }, [parentError, slugError])

  useEffect(
    () => () => {
      activeDiscardIntent.current?.resolve(false)
      activeDiscardIntent.current = undefined
    },
    [],
  )

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    element.showModal()
    nameInput.current?.focus()

    return () => element.close()
  }, [])

  useEffect(() => {
    if (baseCategory || slugEdited || draft.name.trim().length === 0) return
    const controller = new AbortController()
    const timeout = window.setTimeout(() => {
      setSuggestionPending(true)
      void suggestCategorySlug(
        { name: draft.name.trim() },
        undefined,
        controller.signal,
      )
        .then((result) => {
          if (!controller.signal.aborted && !slugEdited) {
            setDraft((current) => ({ ...current, slug: result.slug }))
          }
        })
        .catch(() => undefined)
        .finally(() => {
          if (!controller.signal.aborted) setSuggestionPending(false)
        })
    }, 250)

    return () => {
      window.clearTimeout(timeout)
      controller.abort()
    }
  }, [baseCategory, draft.name, slugEdited])

  const change = <K extends keyof CategoryDraft>(
    key: K,
    value: CategoryDraft[K],
  ) => {
    setDraft((current) => ({ ...current, [key]: value }))
    setError(undefined)
    if (key === 'slug') setSlugError(undefined)
    if (key === 'parentId') setParentError(undefined)
  }

  function settleDiscardConfirmation(confirmed: boolean) {
    const active = activeDiscardIntent.current
    activeDiscardIntent.current = undefined
    setDiscardPrompt(undefined)
    active?.resolve(confirmed)
    window.requestAnimationFrame(() => previousFocus.current?.focus())
  }

  const close = useCallback(async () => {
    if (pending) return
    if (!(await requestExitConfirmation(closeIntent.current))) return
    onClose()
  }, [onClose, pending, requestExitConfirmation])

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    const onPointerDown = (event: PointerEvent) => {
      backdropPointerDown.current = event.target === element
    }
    const onPointerUp = (event: PointerEvent) => {
      if (event.target !== element) backdropPointerDown.current = false
    }
    const onPointerCancel = () => {
      backdropPointerDown.current = false
    }
    const onClick = (event: MouseEvent) => {
      if (event.target === element && backdropPointerDown.current) void close()
      backdropPointerDown.current = false
    }
    element.addEventListener('pointerdown', onPointerDown)
    element.addEventListener('pointerup', onPointerUp)
    element.addEventListener('pointercancel', onPointerCancel)
    element.addEventListener('click', onClick)

    return () => {
      element.removeEventListener('pointerdown', onPointerDown)
      element.removeEventListener('pointerup', onPointerUp)
      element.removeEventListener('pointercancel', onPointerCancel)
      element.removeEventListener('click', onClick)
    }
  }, [close])

  const latestVersion = async () => {
    if (!baseCategory) return
    try {
      setLatest(await getCategory(baseCategory.id))
    } catch {
      setError(t('errors.latestUnavailable'))
    }
  }

  const submit = async (
    event: { preventDefault: () => void },
    useLatest = false,
  ) => {
    event.preventDefault()
    if (pending) return
    if (draft.imageAction === 'SET' && !draft.imageAssetId) {
      setError(t('image.errors.uploadFailed'))

      return
    }
    setPending(true)
    setError(undefined)
    setSlugError(undefined)
    try {
      if (baseCategory) {
        const body = updateCategoryBody(
          draft,
          useLatest && latest ? latest.version : baseCategory.version,
        )
        await updateCategory(baseCategory.id, body)
      } else {
        const body = createCategoryBody(draft)
        await createCategory(body)
      }
      onSaved()
    } catch (caught) {
      const apiError = caught instanceof ApiError ? caught : undefined
      if (apiError?.code === 'CATEGORY_SLUG_CONFLICT')
        setSlugError(t('errors.slugConflict'))
      if (
        apiError?.code === 'CATEGORY_DEPTH_EXCEEDED' ||
        apiError?.code === 'INVALID_CATEGORY_HIERARCHY'
      )
        setParentError(t(`errors.${apiError.code}`))
      setError(errorMessage(caught, t))
      if (apiError?.code === 'CATEGORY_VERSION_CONFLICT') await latestVersion()
    } finally {
      setPending(false)
    }
  }

  const latestChangedFields =
    latest && baseCategory
      ? (
          [
            'name',
            'slug',
            'description',
            'parentId',
            'status',
            'visibility',
            'imageAssetId',
          ] as const
        )
          .filter((field) => latest[field] !== baseCategory[field])
          .map((field) =>
            t(
              `fields.${field === 'parentId' ? 'parent' : field === 'imageAssetId' ? 'image' : field}`,
            ),
          )
      : []

  function handleDiscardKeyDown(event: KeyboardEvent<HTMLElement>) {
    if (event.key === 'Escape') {
      event.preventDefault()
      event.stopPropagation()
      settleDiscardConfirmation(false)
    } else if (event.key === 'Tab') {
      const discardButton =
        event.currentTarget.querySelector<HTMLButtonElement>(
          '[data-discard-action]',
        )
      if (!discardButton) return
      if (
        event.shiftKey &&
        document.activeElement === keepEditingButton.current
      ) {
        event.preventDefault()
        discardButton.focus()
      } else if (!event.shiftKey && document.activeElement === discardButton) {
        event.preventDefault()
        keepEditingButton.current?.focus()
      }
    }
  }

  return (
    <>
      <dialog
        ref={dialog}
        className="fixed inset-y-0 right-0 left-auto z-50 m-0 h-dvh max-h-none w-[min(100%,37.5rem)] max-w-none overflow-hidden border-0 border-l border-border bg-card p-0 text-foreground shadow-[var(--shadow-overlay)] backdrop:bg-[var(--modal-backdrop)] max-[760px]:inset-0 max-[760px]:w-full max-[760px]:border-l-0"
        aria-labelledby="category-form-title"
        onCancel={(event) => {
          if (event.target !== event.currentTarget) return
          event.preventDefault()
          if (discardPrompt) settleDiscardConfirmation(false)
          else void close()
        }}
      >
        <div className="grid h-full min-h-0 grid-rows-[minmax(0,1fr)]">
          <div hidden={!sessionUnavailable}>
            <SessionState compact />
          </div>
          <div
            className="grid min-h-0 grid-rows-[auto_minmax(0,1fr)]"
            inert={discardPrompt || sessionUnavailable ? true : undefined}
            aria-hidden={discardPrompt ? true : undefined}
            aria-busy={sessionUnavailable ? true : undefined}
          >
            <header className="flex min-w-0 items-center justify-between gap-4 border-b border-border bg-card px-6 py-5 max-[32rem]:px-4">
              <h2
                id="category-form-title"
                className="m-0 text-2xl font-semibold tracking-tight"
              >
                {baseCategory ? t('form.editTitle') : t('form.createTitle')}
              </h2>
              <Button
                variant="ghost"
                size="icon"
                type="button"
                aria-label={t('actions.close')}
                onClick={() => void close()}
                disabled={pending}
              >
                <X aria-hidden="true" />
              </Button>
            </header>
            <form
              className="grid min-h-0 grid-rows-[minmax(0,1fr)_auto] gap-0"
              onSubmit={(event) => void submit(event)}
            >
              <div className="grid min-h-0 content-start gap-4 overflow-y-auto overscroll-contain p-6 max-[32rem]:px-4">
                <div className="grid min-w-0 gap-1.5">
                  <FieldLabel
                    htmlFor="category-name"
                    label={t('fields.name')}
                    required
                  />
                  <input
                    className={categoryControlClass}
                    id="category-name"
                    ref={nameInput}
                    autoComplete="off"
                    maxLength={200}
                    required
                    aria-required="true"
                    value={draft.name}
                    onChange={(event) =>
                      change('name', event.currentTarget.value)
                    }
                  />
                </div>
                <CategoryImageField
                  key={imageWorkflowGeneration}
                  {...(baseCategory
                    ? {
                        savedAssetId: baseCategory.imageAssetId,
                        savedImage: baseCategory.image,
                      }
                    : {})}
                  action={draft.imageAction}
                  {...(draft.imageAssetId
                    ? { selectedAssetId: draft.imageAssetId }
                    : {})}
                  onSet={(id) =>
                    setDraft((current) => ({
                      ...current,
                      imageAction: 'SET',
                      imageAssetId: id,
                    }))
                  }
                  onRemove={() =>
                    setDraft((current) => ({
                      ...current,
                      imageAction: 'REMOVE',
                      imageAssetId: undefined,
                    }))
                  }
                  onKeep={() =>
                    setDraft((current) => ({
                      ...current,
                      imageAction: 'KEEP',
                      imageAssetId: undefined,
                    }))
                  }
                  onWorkflowChange={updateImageWorkflow}
                />
                <div className="grid min-w-0 gap-1.5">
                  <FieldLabel
                    htmlFor="category-slug"
                    label={t('fields.slug')}
                    required={Boolean(baseCategory || draft.slug)}
                  />
                  <input
                    className={categoryControlClass}
                    id="category-slug"
                    ref={slugInput}
                    autoComplete="off"
                    maxLength={200}
                    pattern="[a-z0-9]+(-[a-z0-9]+)*"
                    required={Boolean(baseCategory || draft.slug)}
                    aria-required={Boolean(baseCategory || draft.slug)}
                    value={draft.slug}
                    onChange={(event) => {
                      setSlugEdited(true)
                      change('slug', event.currentTarget.value)
                    }}
                    aria-invalid={Boolean(slugError)}
                    aria-describedby={
                      slugError ? 'category-slug-error' : undefined
                    }
                  />
                  {!baseCategory && (
                    <span className="flex items-center justify-between gap-3 text-xs font-normal text-muted-foreground">
                      {suggestionPending
                        ? t('form.suggestingSlug')
                        : t('form.slugHint')}
                      {slugEdited && (
                        <button
                          type="button"
                          className="text-action"
                          onClick={() => {
                            setSlugEdited(false)
                            change('slug', '')
                          }}
                        >
                          {t('actions.regenerateSlug')}
                        </button>
                      )}
                    </span>
                  )}
                  {slugError && (
                    <span
                      id="category-slug-error"
                      className="text-[0.8125rem] text-destructive"
                    >
                      {slugError}
                    </span>
                  )}
                </div>
                <div className="grid min-w-0 gap-1.5">
                  <FieldLabel
                    htmlFor="category-description"
                    label={t('fields.description')}
                  />
                  <textarea
                    className={`${categoryControlClass} resize-y`}
                    id="category-description"
                    rows={4}
                    value={draft.description}
                    onChange={(event) =>
                      change(
                        'description',
                        limitCodePoints(
                          event.currentTarget.value,
                          DESCRIPTION_MAX_CODE_POINTS,
                        ),
                      )
                    }
                    aria-describedby="category-description-count"
                  />
                  <p
                    id="category-description-count"
                    className="m-0 text-right text-xs text-muted-foreground tabular-nums"
                    aria-live="polite"
                  >
                    {t('form.descriptionCount', {
                      count: codePointLength(draft.description),
                      max: DESCRIPTION_MAX_CODE_POINTS,
                    })}
                  </p>
                </div>
                {!baseCategory && (
                  <CategoryParentPicker
                    value={draft.parentId}
                    categoryName={draft.name.trim()}
                    excludeCategoryId={category?.id}
                    onChange={(parentId) => change('parentId', parentId)}
                    error={parentError}
                    triggerRef={parentTrigger}
                    portalContainer={dialog}
                  />
                )}
                <div className="grid grid-cols-2 gap-3 max-[32rem]:grid-cols-1">
                  <div className="grid min-w-0 gap-1.5">
                    <FieldLabel
                      htmlFor="category-status"
                      label={t('fields.status')}
                      help={{
                        ariaLabel: t('form.showHelp', {
                          field: t('fields.status'),
                        }),
                        text: t('list.statusHelp'),
                        portalContainer: dialog,
                      }}
                    />
                    <SelectField
                      id="category-status"
                      value={draft.status}
                      portalContainer={dialog}
                      onValueChange={(value) =>
                        change('status', value as CategoryDraft['status'])
                      }
                      options={['INACTIVE', 'ACTIVE'].map((value) => ({
                        value,
                        label: t(`values.${value}`),
                      }))}
                    />
                  </div>
                  <div className="grid min-w-0 gap-1.5">
                    <FieldLabel
                      htmlFor="category-visibility"
                      label={t('fields.visibility')}
                      help={{
                        ariaLabel: t('form.showHelp', {
                          field: t('fields.visibility'),
                        }),
                        text: t('list.visibilityHelp'),
                        align: 'end',
                        portalContainer: dialog,
                      }}
                    />
                    <SelectField
                      id="category-visibility"
                      value={draft.visibility}
                      disabled={draft.status === 'INACTIVE'}
                      portalContainer={dialog}
                      onValueChange={(value) =>
                        change(
                          'visibility',
                          value as CategoryDraft['visibility'],
                        )
                      }
                      options={['PRIVATE', 'PUBLIC'].map((value) => ({
                        value,
                        label: t(`values.${value}`),
                      }))}
                    />
                  </div>
                </div>
                {baseCategory && (
                  <section
                    className="border-t border-border pt-4"
                    aria-label={t('form.audit')}
                  >
                    <h3 className="mt-0 mb-2.5 text-sm">{t('form.audit')}</h3>
                    <p className="-mt-2 mb-3 text-[0.8125rem] leading-6 text-muted-foreground">
                      {t('form.auditNameNote')}
                    </p>
                    <dl className="m-0 grid gap-2">
                      <div className="grid grid-cols-[minmax(6rem,0.7fr)_minmax(0,1.3fr)] gap-3 text-[0.8125rem]">
                        <dt className="text-muted-foreground">
                          {t('fields.createdBy')}
                        </dt>
                        <dd className="m-0 wrap-break-word">
                          {baseCategory.createdBy === subject && displayName
                            ? displayName
                            : baseCategory.createdBy}
                        </dd>
                      </div>
                      <div className="grid grid-cols-[minmax(6rem,0.7fr)_minmax(0,1.3fr)] gap-3 text-[0.8125rem]">
                        <dt className="text-muted-foreground">
                          {t('fields.createdAt')}
                        </dt>
                        <dd className="m-0 wrap-break-word">
                          {new Intl.DateTimeFormat(i18n.language, {
                            dateStyle: 'medium',
                            timeStyle: 'short',
                          }).format(new Date(baseCategory.createdAt))}
                        </dd>
                      </div>
                      <div className="grid grid-cols-[minmax(6rem,0.7fr)_minmax(0,1.3fr)] gap-3 text-[0.8125rem]">
                        <dt className="text-muted-foreground">
                          {t('fields.updatedBy')}
                        </dt>
                        <dd className="m-0 wrap-break-word">
                          {baseCategory.updatedBy === subject && displayName
                            ? displayName
                            : baseCategory.updatedBy}
                        </dd>
                      </div>
                      <div className="grid grid-cols-[minmax(6rem,0.7fr)_minmax(0,1.3fr)] gap-3 text-[0.8125rem]">
                        <dt className="text-muted-foreground">
                          {t('fields.updatedAt')}
                        </dt>
                        <dd className="m-0 wrap-break-word">
                          {new Intl.DateTimeFormat(i18n.language, {
                            dateStyle: 'medium',
                            timeStyle: 'short',
                          }).format(new Date(baseCategory.updatedAt))}
                        </dd>
                      </div>
                    </dl>
                  </section>
                )}
                {error && (
                  <div className={categoryAlertClass} role="alert">
                    <p className="m-0">{error}</p>
                    {latest && (
                      <div className="flex flex-wrap items-center gap-2">
                        <p className="m-0">
                          {t('form.latestCategory', {
                            name: latest.name,
                            version: latest.version,
                          })}
                        </p>
                        {latestChangedFields.length > 0 && (
                          <p className="m-0">
                            {t('form.latestChangedFields', {
                              fields: latestChangedFields.join(', '),
                            })}
                          </p>
                        )}
                        <Button
                          variant="outline"
                          type="button"
                          onClick={() => {
                            const freshDraft = initialCategoryDraft(latest)
                            setBaseCategory(latest)
                            setBaseline(freshDraft)
                            setDraft(freshDraft)
                            setImageWorkflowGeneration(
                              (generation) => generation + 1,
                            )
                            setImageWorkflow({
                              pending: false,
                              recoveryAvailable: false,
                            })
                            setLatest(undefined)
                            setError(undefined)
                            setParentError(undefined)
                            setSlugError(undefined)
                          }}
                        >
                          {t('actions.reloadLatest')}
                        </Button>
                        <Button
                          variant="outline"
                          type="button"
                          onClick={(event) => void submit(event, true)}
                        >
                          {t('actions.saveAgainstLatest')}
                        </Button>
                      </div>
                    )}
                  </div>
                )}
              </div>
              <footer className="relative flex items-center justify-end gap-3 border-t border-border bg-card px-6 pt-3.5 pb-[max(0.875rem,env(safe-area-inset-bottom))] max-[32rem]:px-4">
                <Button
                  variant="outline"
                  type="button"
                  onClick={() => void close()}
                  disabled={pending}
                >
                  {t('actions.cancel')}
                </Button>
                <Button
                  variant="default"
                  type="submit"
                  disabled={pending || !dirty}
                >
                  {pending ? t('actions.saving') : t('actions.save')}
                </Button>
              </footer>
            </form>
          </div>
        </div>
      </dialog>
      {discardPrompt &&
        createPortal(
          <dialog
            ref={discardDialog}
            className="fixed inset-0 m-0 h-dvh max-h-none w-screen max-w-none overflow-visible border-0 bg-transparent p-0 text-foreground backdrop:bg-transparent"
            aria-labelledby="category-discard-title"
            onKeyDown={handleDiscardKeyDown}
            onCancel={(event) => {
              event.preventDefault()
              settleDiscardConfirmation(false)
            }}
          >
            <div className="absolute inset-0 grid place-items-center bg-[var(--modal-backdrop)] p-4">
              <section
                className="w-[min(100%,26rem)] rounded-xl border border-border bg-card p-5 text-foreground shadow-[var(--shadow-overlay)]"
                role="alertdialog"
                aria-modal="true"
                aria-labelledby="category-discard-title"
                aria-describedby="category-discard-description"
              >
                <h2 id="category-discard-title" className="m-0 text-lg">
                  {t('form.discardTitle')}
                </h2>
                <p
                  id="category-discard-description"
                  className="my-3 leading-6 text-muted-foreground"
                >
                  {discardPrompt === 'pending'
                    ? t('form.pendingLeaveConfirm')
                    : discardPrompt === 'upload'
                      ? t('form.pendingUploadDiscardConfirm')
                      : discardPrompt === 'recovery'
                        ? t('form.recoverableUploadDiscardConfirm')
                        : t('form.discardConfirm')}
                </p>
                <div className="flex flex-wrap justify-end gap-2">
                  <Button
                    ref={keepEditingButton}
                    variant="outline"
                    type="button"
                    onClick={() => settleDiscardConfirmation(false)}
                  >
                    {t('form.keepEditing')}
                  </Button>
                  <Button
                    data-discard-action
                    variant="destructive"
                    type="button"
                    onClick={() => settleDiscardConfirmation(true)}
                  >
                    {t('form.discardChanges')}
                  </Button>
                </div>
              </section>
            </div>
          </dialog>,
          document.body,
        )}
    </>
  )
}

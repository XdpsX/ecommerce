import {
  acceptVariantOption,
  useVariantOption,
  variantOptionApi,
  variantOptionDetailOptions,
} from '../api/variantOptions'
import {
  initialOptionDraft,
  initialValueDraft,
  isValidName,
  updateOptionBody,
  validVariantCode,
  type VariantOptionDraft,
  type VariantValueDraft,
} from '../model/variantOptionDraft'
import {
  isCompleteVariantValueOrder,
  orderedVariantValueIds,
} from '../model/variantValueOrder'
import { useSession } from '@/features/auth'
import { ApiError } from '@/shared/api/client'
import type {
  CreateVariantValue,
  ReorderVariantValues,
  UpdateVariantOption,
  UpdateVariantValue,
  VariantOption,
  VariantValue,
} from '@/shared/api/generated/model'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { useQueryClient } from '@tanstack/react-query'
import { Link, useBlocker, useParams, useSearch } from '@tanstack/react-router'
import { ArrowDown, ArrowUp } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

type Review = {
  base: VariantOption
  latest?: VariantOption
  description: string
}
type ValueEditor = { id?: string; draft: VariantValueDraft }
type SubmittedCommand =
  | CreateVariantValue
  | ReorderVariantValues
  | UpdateVariantOption
  | UpdateVariantValue
type PendingUncertain = {
  kind: string
  base: VariantOption
  submitted: SubmittedCommand
}

const inputClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-3 text-sm focus-visible:outline-3 focus-visible:outline-ring/30 disabled:bg-muted'

export function VariantOptionDetailPage() {
  const { optionId } = useParams({ from: '/variant-options/$optionId' })
  const { subject } = useSession()

  return (
    <VariantOptionDetailContent
      key={`${optionId}:${subject ?? 'unknown'}`}
      optionId={optionId}
    />
  )
}

function VariantOptionDetailContent({ optionId }: { optionId: string }) {
  const search = useSearch({ from: '/variant-options/$optionId' })
  const { t, i18n } = useTranslation('variantOptions')
  const { subject, displayName } = useSession()
  const client = useQueryClient()
  const query = useVariantOption(optionId)
  const [editingMetadata, setEditingMetadata] = useState(false)
  const [editorBase, setEditorBase] = useState<VariantOption>()
  const [metadata, setMetadata] = useState<VariantOptionDraft>()
  const [valueEditor, setValueEditor] = useState<ValueEditor>()
  const [ordering, setOrdering] = useState<string[]>()
  const [review, setReview] = useState<Review>()
  const [uncertain, setUncertain] = useState<PendingUncertain>()
  const [latest, setLatest] = useState<VariantOption>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [writeDenied, setWriteDenied] = useState(false)
  const [missing, setMissing] = useState(false)
  const [announcement, setAnnouncement] = useState('')
  const saveAnother = useRef(false)
  const requestGeneration = useRef(0)
  const focusName = useRef<HTMLInputElement>(null)
  const option = query.data
  const valueEditorOpen = valueEditor !== undefined
  const values = option
    ? [...option.values].sort((a, b) => a.position - b.position)
    : []
  const reviewedValueId = review?.description.startsWith('edit-value:')
    ? review.description.slice('edit-value:'.length)
    : undefined
  const reviewedValue = reviewedValueId
    ? {
        base: review?.base.values.find((value) => value.id === reviewedValueId),
        latest: review?.latest?.values.find(
          (value) => value.id === reviewedValueId,
        ),
      }
    : undefined
  const reviewedValueDraft =
    reviewedValueId && valueEditor?.id === reviewedValueId
      ? valueEditor.draft
      : undefined
  const uncertainSubmittedName =
    uncertain && 'name' in uncertain.submitted
      ? uncertain.submitted.name
      : undefined
  const uncertainSubmittedCode =
    uncertain && 'code' in uncertain.submitted
      ? uncertain.submitted.code
      : undefined
  const uncertainSubmittedStatus =
    uncertain && 'status' in uncertain.submitted
      ? uncertain.submitted.status
      : undefined
  const uncertainSubmittedOrder =
    uncertain && 'orderedIds' in uncertain.submitted
      ? uncertain.submitted.orderedIds
      : undefined
  const dirty = editingMetadata || Boolean(valueEditor) || Boolean(ordering)
  const reviewedCommandMatchesEditor =
    (review?.description === 'metadata' &&
      editingMetadata &&
      Boolean(metadata)) ||
    (review?.description === 'add-value' &&
      valueEditor !== undefined &&
      valueEditor.id === undefined) ||
    (review?.description.startsWith('edit-value:') === true &&
      valueEditor?.id === review.description.slice('edit-value:'.length)) ||
    (review?.description === 'order' && ordering !== undefined)

  useEffect(() => {
    const generationRef = requestGeneration
    generationRef.current++

    return () => {
      generationRef.current++
    }
  }, [])

  useBlocker({
    shouldBlockFn: () => {
      if (busy) return true
      if (!dirty && !uncertain && !review) return false

      return !window.confirm(t('navigation.confirmDiscard'))
    },
    enableBeforeUnload: false,
  })
  useEffect(() => {
    if (!dirty && !busy && !uncertain && !review) return

    return registerNavigationGuard(() => {
      if (busy) return false

      return window.confirm(t('navigation.confirmDiscard'))
    })
  }, [busy, dirty, review, t, uncertain])
  useEffect(() => {
    if (!editingMetadata && !valueEditorOpen) return
    const frame = window.requestAnimationFrame(() => focusName.current?.focus())

    return () => window.cancelAnimationFrame(frame)
  }, [editingMetadata, valueEditorOpen])
  useEffect(() => {
    if (!dirty && !busy && !uncertain && !review) return
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', warn)

    return () => window.removeEventListener('beforeunload', warn)
  }, [busy, dirty, review, uncertain])

  const adopt = async (
    next: VariantOption,
    generation = requestGeneration.current,
  ) => {
    await acceptVariantOption(client, next)
    if (generation !== requestGeneration.current) return
    setMetadata(undefined)
    setEditingMetadata(false)
    setEditorBase(undefined)
    setValueEditor(undefined)
    setOrdering(undefined)
    setReview(undefined)
    setUncertain(undefined)
    setLatest(undefined)
    setError('')
  }

  const retireRecovery = () => {
    requestGeneration.current++
    setReview(undefined)
    setUncertain(undefined)
    setLatest(undefined)
    setError('')
  }

  const fetchLatest = async () => {
    const generation = requestGeneration.current
    setError('')
    try {
      const value = await client.query({
        ...variantOptionDetailOptions(optionId),
        staleTime: 0,
      })
      if (generation !== requestGeneration.current) return undefined
      setLatest(value)
      setReview((current) =>
        current ? { ...current, latest: value } : current,
      )

      return value
    } catch (cause) {
      if (generation !== requestGeneration.current) return undefined
      setError(
        cause instanceof ApiError && cause.status === 404
          ? t('errors.missing')
          : t('errors.reconcileFailed'),
      )
      if (cause instanceof ApiError && cause.status === 404) setMissing(true)

      return undefined
    }
  }

  const handleFailure = async (
    cause: unknown,
    base: VariantOption,
    description: string,
    submitted: SubmittedCommand,
  ) => {
    if (cause instanceof ApiError && cause.code === 'CSRF_INVALID') {
      setError(t('errors.csrf'))
    } else if (cause instanceof ApiError && cause.status === 401) {
      setError(t('errors.sessionExpired'))
    } else if (cause instanceof ApiError && cause.status === 403) {
      setWriteDenied(true)
      setError(t('errors.writeForbidden'))
    } else if (cause instanceof ApiError && cause.status === 404) {
      setMissing(true)
      setError(t('errors.missing'))
    } else if (
      cause instanceof ApiError &&
      cause.status === 409 &&
      cause.code === 'VARIANT_OPTION_VERSION_CONFLICT'
    ) {
      const current = await fetchLatest()
      setReview({ base, ...(current ? { latest: current } : {}), description })
    } else if (
      cause instanceof ApiError &&
      (cause.status === 0 || cause.status >= 500)
    ) {
      setReview(undefined)
      setLatest(undefined)
      setUncertain({ kind: description, base, submitted })
      setError(t('errors.uncertain'))
    } else {
      setError(
        cause instanceof ApiError &&
          cause.code === 'VARIANT_VALUE_CODE_CONFLICT'
          ? t('errors.valueCodeConflict')
          : cause instanceof ApiError &&
              cause.code === 'VARIANT_VALUE_NAME_CONFLICT'
            ? t('errors.valueNameConflict')
            : cause instanceof ApiError &&
                cause.code === 'VARIANT_OPTION_NAME_CONFLICT'
              ? t('errors.nameConflict')
              : t('errors.request'),
      )
    }
  }

  const perform = async (
    description: string,
    operation: (version: number) => Promise<VariantOption>,
    submittedBody: (version: number) => SubmittedCommand,
    source = editorBase ?? option,
  ) => {
    if (!source || busy || writeDenied || missing || review || uncertain) return
    setBusy(true)
    setError('')
    const base = source
    const submitted = submittedBody(base.version)
    const generation = requestGeneration.current
    try {
      const result = await operation(base.version)
      if (generation !== requestGeneration.current) return
      await adopt(result, generation)
      if (generation !== requestGeneration.current) return
      toast.success(t('feedback.saved'))
      if (description === 'add-value' && saveAnother.current) {
        const retainedStatus = valueEditor?.draft.status ?? 'INACTIVE'
        setEditorBase(result)
        setValueEditor({
          draft: { ...initialValueDraft(), status: retainedStatus },
        })
        window.requestAnimationFrame(() => focusName.current?.focus())
      }
    } catch (cause) {
      if (generation !== requestGeneration.current) return
      await handleFailure(cause, base, description, submitted)
    } finally {
      if (generation === requestGeneration.current) {
        saveAnother.current = false
        setBusy(false)
      }
    }
  }

  const reviewedCommandBody = (expectedVersion: number): SubmittedCommand => {
    if (!review?.latest || !reviewedCommandMatchesEditor || uncertain)
      throw new Error('No reviewed command')
    const kind = review.description
    if (kind === 'metadata' && metadata)
      return updateOptionBody(metadata, expectedVersion)
    if (kind === 'add-value' && valueEditor)
      return {
        ...valueCreateBody(valueEditor.draft),
        expectedVersion,
      }
    if (kind.startsWith('edit-value:') && valueEditor?.id)
      return {
        name: valueEditor.draft.name.trim().normalize('NFC'),
        status: valueEditor.draft.status,
        expectedVersion,
      }
    if (
      kind === 'order' &&
      ordering &&
      review.latest &&
      isCompleteVariantValueOrder(ordering, review.latest.values)
    ) {
      return {
        orderedIds: ordering,
        expectedVersion,
      }
    }
    throw new Error('The reviewed command is no longer available')
  }

  const retryReviewed = async (submitted: SubmittedCommand) => {
    if (!review?.latest || !reviewedCommandMatchesEditor || uncertain)
      throw new Error('No reviewed command')
    const kind = review.description
    if (kind === 'metadata')
      return variantOptionApi.update(optionId, submitted as UpdateVariantOption)
    if (kind === 'add-value')
      return variantOptionApi.addValue(
        optionId,
        submitted as CreateVariantValue,
      )
    if (kind.startsWith('edit-value:') && valueEditor?.id)
      return variantOptionApi.updateValue(
        optionId,
        valueEditor.id,
        submitted as UpdateVariantValue,
      )
    if (kind === 'order')
      return variantOptionApi.reorder(
        optionId,
        submitted as ReorderVariantValues,
      )
    throw new Error('The reviewed command is no longer available')
  }

  const reviewedRetry = async () => {
    if (
      !review?.latest ||
      !reviewedCommandMatchesEditor ||
      uncertain ||
      !option ||
      busy
    )
      return
    if (
      review.description === 'order' &&
      (!ordering ||
        !isCompleteVariantValueOrder(ordering, review.latest.values))
    ) {
      setError(t('errors.orderChanged'))

      return
    }
    const currentReview = review
    const reviewedLatest = currentReview.latest as VariantOption
    const submitted = reviewedCommandBody(reviewedLatest.version)
    const generation = requestGeneration.current
    setBusy(true)
    setError('')
    try {
      // The reviewed latest aggregate is the explicit baseline for this one resubmission.
      const result = await retryReviewed(submitted)
      if (generation !== requestGeneration.current) return
      await adopt(result, generation)
      if (generation !== requestGeneration.current) return
      toast.success(t('feedback.saved'))
    } catch (cause) {
      if (generation !== requestGeneration.current) return
      await handleFailure(
        cause,
        reviewedLatest,
        currentReview.description,
        submitted,
      )
    } finally {
      if (generation === requestGeneration.current) setBusy(false)
    }
  }

  const valueCreateBody = (draft: VariantValueDraft) => ({
    name: draft.name.trim().normalize('NFC'),
    ...(draft.code !== '' ? { code: draft.code.trim() } : {}),
    status: draft.status,
  })

  const saveMetadata = () => {
    if (!option || !metadata || !isValidName(metadata.name))
      return setError(t('errors.invalidName'))
    const draft = metadata
    void perform(
      'metadata',
      (version) =>
        variantOptionApi.update(optionId, updateOptionBody(draft, version)),
      (version) => updateOptionBody(draft, version),
    )
  }

  const saveValue = () => {
    if (!option || !valueEditor || !isValidName(valueEditor.draft.name))
      return setError(t('errors.invalidName'))
    if (
      !valueEditor.id &&
      valueEditor.draft.code !== '' &&
      !validVariantCode(valueEditor.draft.code)
    )
      return setError(t('errors.invalidCode'))
    const draft = valueEditor
    if (draft.id) {
      void perform(
        `edit-value:${draft.id}`,
        (version) =>
          variantOptionApi.updateValue(optionId, draft.id!, {
            name: draft.draft.name.trim().normalize('NFC'),
            status: draft.draft.status,
            expectedVersion: version,
          }),
        (version) => ({
          name: draft.draft.name.trim().normalize('NFC'),
          status: draft.draft.status,
          expectedVersion: version,
        }),
      )
    } else {
      void perform(
        'add-value',
        (version) =>
          variantOptionApi.addValue(optionId, {
            ...valueCreateBody(draft.draft),
            expectedVersion: version,
          }),
        (version) => ({
          ...valueCreateBody(draft.draft),
          expectedVersion: version,
        }),
      )
    }
  }

  const saveValueAndAddAnother = () => {
    if (
      !valueEditor ||
      valueEditor.id ||
      !isValidName(valueEditor.draft.name) ||
      (valueEditor.draft.code !== '' &&
        !validVariantCode(valueEditor.draft.code))
    )
      return saveValue()
    saveAnother.current = true
    saveValue()
  }

  const saveOrder = () => {
    const base = editorBase ?? option
    if (
      !base ||
      !ordering ||
      !isCompleteVariantValueOrder(ordering, base.values)
    )
      return setError(t('errors.orderChanged'))
    if (ordering.join('|') === orderedVariantValueIds(base.values).join('|')) {
      setOrdering(undefined)
      setEditorBase(undefined)

      return
    }
    const ids = [...ordering]
    void perform(
      'order',
      (version) =>
        variantOptionApi.reorder(optionId, {
          orderedIds: ids,
          expectedVersion: version,
        }),
      (version) => ({ orderedIds: ids, expectedVersion: version }),
    )
  }

  const rebuildOrderFromLatest = () => {
    if (!review?.latest) return
    client.setQueryData(
      variantOptionDetailOptions(optionId).queryKey,
      review.latest,
    )
    setEditorBase(review.latest)
    setOrdering(orderedVariantValueIds(review.latest.values))
    setReview(undefined)
    setLatest(undefined)
    setError('')
  }

  if (query.isLoading)
    return (
      <div role="status" className="grid gap-3">
        <span className="h-10 animate-pulse rounded-md bg-muted" />
        <span className="h-28 animate-pulse rounded-md bg-muted" />
      </div>
    )
  if (query.isError && !option)
    return (
      <section className="grid justify-items-start gap-3">
        <h1 className="text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]">
          {query.error instanceof ApiError && query.error.status === 403
            ? t('errors.readForbiddenTitle')
            : query.error instanceof ApiError && query.error.status === 404
              ? t('errors.missing')
              : t('errors.loadFailed')}
        </h1>
        <Button variant="outline" onClick={() => void query.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (!option) return null

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="variant-option-detail-title"
    >
      <header className="grid gap-3">
        <Link
          to="/variant-options"
          search={{ ...search }}
          className="w-fit text-sm text-primary underline-offset-4 hover:underline"
        >
          ← {t('actions.backToList')}
        </Link>
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <h1
              id="variant-option-detail-title"
              className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] break-words max-[47.5rem]:text-[1.5625rem]"
            >
              {option.name}
            </h1>
            <p className="mt-1 font-mono text-sm break-all text-muted-foreground">
              {option.code}
            </p>
          </div>
          <span className="rounded-md border px-2.5 py-1 text-sm">
            {t(`values.${option.status}`)}
          </span>
        </div>
        <div className="grid gap-1 text-sm text-muted-foreground">
          <p className="m-0">
            {t('detail.createdAudit', {
              actor:
                option.createdBy === subject && displayName
                  ? displayName
                  : option.createdBy,
              date: new Date(option.createdAt).toLocaleString(i18n.language),
            })}
          </p>
          <p className="m-0">
            {t('detail.updatedAudit', {
              actor:
                option.updatedBy === subject && displayName
                  ? displayName
                  : option.updatedBy,
              date: new Date(option.updatedAt).toLocaleString(i18n.language),
            })}
          </p>
        </div>
      </header>

      {error && (
        <p
          role="alert"
          tabIndex={-1}
          className="rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive"
        >
          {error}
        </p>
      )}
      {missing && (
        <p role="alert" className="text-sm text-destructive">
          {t('errors.missing')}
        </p>
      )}
      {writeDenied && (
        <p role="status" className="text-sm text-muted-foreground">
          {t('errors.writeDisabled')}
        </p>
      )}

      <section
        className="grid gap-4 border-y border-border py-5"
        aria-labelledby="variant-option-metadata-title"
      >
        <header className="flex flex-wrap items-center justify-between gap-3">
          <h2
            id="variant-option-metadata-title"
            className="m-0 text-lg font-semibold"
          >
            {t('detail.metadata')}
          </h2>
          {!editingMetadata && (
            <Button
              variant="outline"
              disabled={busy || dirty || writeDenied || missing}
              onClick={() => {
                setEditorBase(option)
                setMetadata(initialOptionDraft(option))
                setEditingMetadata(true)
                setError('')
              }}
            >
              {t('actions.edit')}
            </Button>
          )}
        </header>
        {editingMetadata && metadata ? (
          <div className="grid max-w-xl gap-3">
            <label className="grid gap-1.5 text-sm">
              {t('fields.name')}
              <input
                ref={focusName}
                className={inputClass}
                value={metadata.name}
                disabled={busy}
                onChange={(event) =>
                  setMetadata(
                    (draft) =>
                      draft && { ...draft, name: event.currentTarget.value },
                  )
                }
              />
            </label>
            <label className="grid gap-1.5 text-sm">
              {t('fields.code')}
              <input
                readOnly
                value={option.code}
                className={`${inputClass} font-mono`}
                aria-describedby="option-code-help"
              />
            </label>
            <p
              id="option-code-help"
              className="m-0 text-xs text-muted-foreground"
            >
              {t('detail.immutableCode')}
            </p>
            <label className="grid gap-1.5 text-sm">
              {t('fields.status')}
              <SelectField
                value={metadata.status}
                disabled={busy}
                options={[
                  { value: 'ACTIVE', label: t('values.ACTIVE') },
                  { value: 'INACTIVE', label: t('values.INACTIVE') },
                ]}
                onValueChange={(value) =>
                  setMetadata(
                    (draft) =>
                      draft && {
                        ...draft,
                        status: value as VariantOptionDraft['status'],
                      },
                  )
                }
              />
            </label>
            <div className="flex flex-wrap justify-end gap-2">
              <Button
                variant="outline"
                disabled={busy}
                onClick={() => {
                  retireRecovery()
                  setMetadata(undefined)
                  setEditingMetadata(false)
                  setEditorBase(undefined)
                }}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  busy || writeDenied || missing || Boolean(review || uncertain)
                }
                onClick={saveMetadata}
              >
                {busy ? t('actions.saving') : t('actions.save')}
              </Button>
            </div>
          </div>
        ) : (
          <dl className="grid max-w-2xl grid-cols-[minmax(7rem,0.3fr)_minmax(0,1fr)] gap-x-5 gap-y-3 text-sm">
            <dt className="text-muted-foreground">{t('fields.name')}</dt>
            <dd className="m-0 break-words">{option.name}</dd>
            <dt className="text-muted-foreground">{t('fields.code')}</dt>
            <dd className="m-0 font-mono break-all">{option.code}</dd>
            <dt className="text-muted-foreground">{t('fields.status')}</dt>
            <dd className="m-0">{t(`values.${option.status}`)}</dd>
            <dt className="text-muted-foreground">
              {t('detail.valueCountLabel')}
            </dt>
            <dd className="m-0">{option.values.length}</dd>
          </dl>
        )}
      </section>

      <section
        className="grid min-w-0 gap-4"
        aria-labelledby="variant-values-title"
      >
        <header className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 id="variant-values-title" className="m-0 text-lg font-semibold">
              {t('detail.values')}
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {t('detail.valuesHelp')}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            {!ordering && !valueEditor && (
              <>
                <Button
                  variant="outline"
                  disabled={busy || dirty || writeDenied || missing}
                  onClick={() => {
                    setEditorBase(option)
                    setValueEditor({ draft: initialValueDraft() })
                    setError('')
                  }}
                >
                  {t('actions.addValue')}
                </Button>
                <Button
                  variant="outline"
                  disabled={
                    busy ||
                    dirty ||
                    option.values.length < 2 ||
                    writeDenied ||
                    missing
                  }
                  onClick={() => {
                    setEditorBase(option)
                    setOrdering(orderedVariantValueIds(option.values))
                    setError('')
                  }}
                >
                  {t('actions.reorder')}
                </Button>
              </>
            )}
          </div>
        </header>
        {valueEditor && (
          <div
            className="grid max-w-2xl gap-3 border-y border-border py-4"
            aria-label={
              valueEditor.id ? t('detail.editValue') : t('detail.addValue')
            }
          >
            <label className="grid gap-1.5 text-sm">
              {t('fields.name')}
              <input
                ref={focusName}
                className={inputClass}
                value={valueEditor.draft.name}
                disabled={busy}
                onChange={(event) =>
                  setValueEditor(
                    (current) =>
                      current && {
                        ...current,
                        draft: {
                          ...current.draft,
                          name: event.currentTarget.value,
                        },
                      },
                  )
                }
              />
            </label>
            {!valueEditor.id && (
              <label className="grid gap-1.5 text-sm">
                {t('fields.code')}
                <input
                  className={`${inputClass} font-mono`}
                  value={valueEditor.draft.code}
                  disabled={busy}
                  onChange={(event) =>
                    setValueEditor(
                      (current) =>
                        current && {
                          ...current,
                          draft: {
                            ...current.draft,
                            code: event.currentTarget.value,
                          },
                        },
                    )
                  }
                  placeholder={t('detail.generatedCode')}
                />
              </label>
            )}
            {valueEditor.id && (
              <p className="m-0 text-sm text-muted-foreground">
                {t('detail.immutableCode')}:{' '}
                <code>
                  {values.find((value) => value.id === valueEditor.id)?.code}
                </code>
              </p>
            )}
            <label className="grid gap-1.5 text-sm">
              {t('fields.status')}
              <SelectField
                value={valueEditor.draft.status}
                disabled={busy}
                options={[
                  { value: 'ACTIVE', label: t('values.ACTIVE') },
                  { value: 'INACTIVE', label: t('values.INACTIVE') },
                ]}
                onValueChange={(value) =>
                  setValueEditor(
                    (current) =>
                      current && {
                        ...current,
                        draft: {
                          ...current.draft,
                          status: value as VariantValueDraft['status'],
                        },
                      },
                  )
                }
              />
            </label>
            <div className="flex flex-wrap justify-end gap-2">
              <Button
                variant="outline"
                disabled={busy}
                onClick={() => {
                  retireRecovery()
                  setValueEditor(undefined)
                  setEditorBase(undefined)
                }}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  busy || writeDenied || missing || Boolean(review || uncertain)
                }
                onClick={saveValue}
              >
                {busy ? t('actions.saving') : t('actions.save')}
              </Button>
              {!valueEditor.id && (
                <Button
                  disabled={
                    busy ||
                    writeDenied ||
                    missing ||
                    Boolean(review || uncertain)
                  }
                  onClick={saveValueAndAddAnother}
                >
                  {t('actions.saveAndAddAnother')}
                </Button>
              )}
            </div>
          </div>
        )}
        {ordering && (
          <div className="grid gap-2 border-y border-border py-4">
            <p className="m-0 text-sm text-muted-foreground">
              {t('detail.orderHelp')}
            </p>
            <ol
              className="m-0 grid list-none gap-2 p-0"
              aria-label={t('detail.orderDraft')}
            >
              {ordering.map((id, index) => {
                const value = option.values.find((item) => item.id === id)
                if (!value) return null

                return (
                  <li
                    key={id}
                    className="flex min-w-0 items-center gap-3 rounded-md border p-3"
                  >
                    <span className="w-7 shrink-0 text-right tabular-nums">
                      {index + 1}
                    </span>
                    <span className="min-w-0 flex-1 break-words">
                      {value.name}
                      <code className="ml-2 text-xs break-all text-muted-foreground">
                        {value.code}
                      </code>
                      {value.status === 'INACTIVE' && (
                        <span className="ml-2 text-xs text-muted-foreground">
                          {t('values.INACTIVE')}
                        </span>
                      )}
                    </span>
                    <Button
                      variant="outline"
                      aria-label={t('detail.moveUp', { name: value.name })}
                      disabled={busy || index === 0}
                      onClick={() =>
                        setOrdering((order) => {
                          if (!order) return order
                          const next = [...order]
                          const previous = next[index - 1]
                          const current = next[index]
                          if (previous === undefined || current === undefined)
                            return next
                          next[index - 1] = current
                          next[index] = previous
                          setAnnouncement(
                            t('detail.position', {
                              name: value.name,
                              position: index,
                            }) ?? '',
                          )

                          return next
                        })
                      }
                    >
                      <ArrowUp aria-hidden="true" />
                    </Button>
                    <Button
                      variant="outline"
                      aria-label={t('detail.moveDown', { name: value.name })}
                      disabled={busy || index === ordering.length - 1}
                      onClick={() =>
                        setOrdering((order) => {
                          if (!order) return order
                          const next = [...order]
                          const current = next[index]
                          const following = next[index + 1]
                          if (current === undefined || following === undefined)
                            return next
                          next[index] = following
                          next[index + 1] = current
                          setAnnouncement(
                            t('detail.position', {
                              name: value.name,
                              position: index + 2,
                            }) ?? '',
                          )

                          return next
                        })
                      }
                    >
                      <ArrowDown aria-hidden="true" />
                    </Button>
                  </li>
                )
              })}
            </ol>
            <p className="sr-only" aria-live="polite">
              {announcement}
            </p>
            <div className="flex justify-end gap-2">
              <Button
                variant="outline"
                disabled={busy}
                onClick={() => {
                  retireRecovery()
                  setOrdering(undefined)
                  setEditorBase(undefined)
                }}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  busy || writeDenied || missing || Boolean(review || uncertain)
                }
                onClick={saveOrder}
              >
                {busy ? t('actions.saving') : t('actions.saveOrder')}
              </Button>
            </div>
          </div>
        )}
        {values.length === 0 && !valueEditor ? (
          <p className="border-y border-border py-6 text-sm text-muted-foreground">
            {t('detail.noValues')}
          </p>
        ) : (
          <ol className="m-0 grid list-none divide-y divide-border border-y border-border p-0">
            {values.map((value, index) => (
              <VariantValueRow
                key={value.id}
                value={value}
                index={index}
                disabled={busy || dirty || writeDenied || missing}
                onEdit={() => {
                  setEditorBase(option)
                  setValueEditor({
                    id: value.id,
                    draft: {
                      name: value.name,
                      code: value.code,
                      status: value.status,
                    },
                  })
                  setError('')
                }}
                t={t}
              />
            ))}
          </ol>
        )}
      </section>

      {review && (
        <section
          className="grid gap-3 rounded-md border border-amber-700/30 bg-amber-50 p-4 text-sm dark:bg-amber-950/20"
          aria-labelledby="variant-review-title"
        >
          <h2 id="variant-review-title" className="m-0 font-semibold">
            {t('recovery.conflictTitle')}
          </h2>
          <p className="m-0">
            {t('recovery.conflictDescription', {
              command: t(
                `recovery.commands.${review.description.startsWith('edit-value') ? 'valueEdit' : review.description === 'add-value' ? 'valueAdd' : review.description}`,
              ),
            })}
          </p>
          <dl className="grid grid-cols-[minmax(6rem,auto)_1fr] gap-x-3 gap-y-1">
            <dt>{t('recovery.baseVersion')}</dt>
            <dd>{review.base.version}</dd>
            <dt>{t('recovery.latestVersion')}</dt>
            <dd>{review.latest?.version ?? t('recovery.unavailable')}</dd>
            <dt>{t('recovery.latestName')}</dt>
            <dd className="break-words">
              {review.latest?.name ?? t('recovery.unavailable')}
            </dd>
            <dt>{t('recovery.latestStatus')}</dt>
            <dd>
              {review.latest
                ? t(`values.${review.latest.status}`)
                : t('recovery.unavailable')}
            </dd>
            <dt>{t('recovery.baseName')}</dt>
            <dd className="break-words">{review.base.name}</dd>
            <dt>{t('recovery.baseStatus')}</dt>
            <dd>{t(`values.${review.base.status}`)}</dd>
            {metadata && (
              <>
                <dt>{t('recovery.draftName')}</dt>
                <dd className="break-words">{metadata.name}</dd>
                <dt>{t('recovery.draftStatus')}</dt>
                <dd>{t(`values.${metadata.status}`)}</dd>
                {review.latest &&
                  review.latest.name !== review.base.name &&
                  metadata.name !== review.latest.name && (
                    <dd className="col-span-2 text-amber-900 dark:text-amber-200">
                      {t('recovery.nameOverwrite')}
                    </dd>
                  )}
                {review.latest &&
                  review.latest.status !== review.base.status &&
                  metadata.status !== review.latest.status && (
                    <dd className="col-span-2 text-amber-900 dark:text-amber-200">
                      {t('recovery.statusOverwrite')}
                    </dd>
                  )}
              </>
            )}
            {reviewedValue && (
              <>
                <dt>{t('recovery.valueName')}</dt>
                <dd className="break-words">
                  {reviewedValue.base?.name ?? t('recovery.unavailable')}
                </dd>
                <dt>{t('recovery.latestValueName')}</dt>
                <dd className="break-words">
                  {reviewedValue.latest?.name ?? t('recovery.unavailable')}
                </dd>
                <dt>{t('recovery.valueDraftName')}</dt>
                <dd className="break-words">
                  {reviewedValueDraft?.name ?? t('recovery.unavailable')}
                </dd>
                <dt>{t('recovery.valueStatus')}</dt>
                <dd>
                  {reviewedValue.base
                    ? t(`values.${reviewedValue.base.status}`)
                    : t('recovery.unavailable')}
                </dd>
                <dt>{t('recovery.latestValueStatus')}</dt>
                <dd>
                  {reviewedValue.latest
                    ? t(`values.${reviewedValue.latest.status}`)
                    : t('recovery.unavailable')}
                </dd>
                <dt>{t('recovery.valueDraftStatus')}</dt>
                <dd>
                  {reviewedValueDraft
                    ? t(`values.${reviewedValueDraft.status}`)
                    : t('recovery.unavailable')}
                </dd>
                {reviewedValue.base &&
                  reviewedValue.latest &&
                  reviewedValueDraft?.name !== undefined &&
                  reviewedValue.latest.name !== reviewedValue.base.name &&
                  reviewedValueDraft.name !== reviewedValue.latest.name && (
                    <dd className="col-span-2 text-amber-900 dark:text-amber-200">
                      {t('recovery.valueNameOverwrite')}
                    </dd>
                  )}
                {reviewedValue.base &&
                  reviewedValue.latest &&
                  reviewedValueDraft?.status !== undefined &&
                  reviewedValue.latest.status !== reviewedValue.base.status &&
                  reviewedValueDraft.status !== reviewedValue.latest.status && (
                    <dd className="col-span-2 text-amber-900 dark:text-amber-200">
                      {t('recovery.valueStatusOverwrite')}
                    </dd>
                  )}
              </>
            )}
          </dl>
          <p className="m-0">
            {t('recovery.valueCount', {
              count: review.latest?.values.length ?? 0,
            })}
          </p>
          {review.latest && (
            <ul
              className="m-0 grid list-none gap-1 border-y border-border py-3 pl-0"
              aria-label={t('recovery.latestValues')}
            >
              {review.latest.values.map((value, index) => (
                <li key={value.id} className="break-words">
                  {index + 1}. {value.name}{' '}
                  <code className="break-all">{value.code}</code> ·{' '}
                  {t(`values.${value.status}`)}
                </li>
              ))}
            </ul>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              variant="outline"
              disabled={busy}
              onClick={() => focusName.current?.focus()}
            >
              {t('actions.continueEditing')}
            </Button>
            <Button
              variant="outline"
              disabled={busy || Boolean(latest)}
              onClick={() => void fetchLatest()}
            >
              {t('actions.retryLoadLatest')}
            </Button>
            <Button
              variant="outline"
              disabled={busy || !review.latest}
              onClick={() => latest && void adopt(latest)}
            >
              {t('actions.loadLatest')}
            </Button>
            {review.description === 'order' &&
              review.latest &&
              !isCompleteVariantValueOrder(
                ordering ?? [],
                review.latest.values,
              ) && (
                <Button
                  variant="outline"
                  disabled={busy}
                  onClick={rebuildOrderFromLatest}
                >
                  {t('actions.rebuildOrder')}
                </Button>
              )}
            <Button
              disabled={
                busy ||
                !review.latest ||
                !reviewedCommandMatchesEditor ||
                Boolean(uncertain) ||
                Boolean(reviewedValueId && !reviewedValue?.latest)
              }
              onClick={() => void reviewedRetry()}
            >
              {busy ? t('actions.saving') : t('actions.reviewedSave')}
            </Button>
          </div>
        </section>
      )}

      {uncertain && (
        <section
          className="grid gap-3 rounded-md border border-border p-4 text-sm"
          aria-labelledby="variant-uncertain-title"
        >
          <h2 id="variant-uncertain-title" className="m-0 font-semibold">
            {t('recovery.uncertainTitle')}
          </h2>
          <p className="m-0">
            {t('recovery.uncertainDescription', {
              command: t(
                `recovery.commands.${uncertain.kind.startsWith('edit-value') ? 'valueEdit' : uncertain.kind === 'add-value' ? 'valueAdd' : uncertain.kind}`,
              ),
            })}
          </p>
          <dl className="grid grid-cols-[minmax(6rem,auto)_1fr] gap-x-3 gap-y-1">
            <dt>{t('recovery.baseVersion')}</dt>
            <dd>{uncertain.base.version}</dd>
            <dt>{t('recovery.submittedVersion')}</dt>
            <dd>{uncertain.submitted.expectedVersion}</dd>
            {uncertainSubmittedName !== undefined && (
              <>
                <dt>{t('recovery.submittedName')}</dt>
                <dd className="break-words">{uncertainSubmittedName}</dd>
              </>
            )}
            {uncertainSubmittedCode !== undefined && (
              <>
                <dt>{t('recovery.submittedCode')}</dt>
                <dd className="font-mono break-all">
                  {uncertainSubmittedCode}
                </dd>
              </>
            )}
            {uncertainSubmittedStatus !== undefined && (
              <>
                <dt>{t('recovery.submittedStatus')}</dt>
                <dd>{t(`values.${uncertainSubmittedStatus}`)}</dd>
              </>
            )}
            {uncertainSubmittedOrder && (
              <>
                <dt>{t('recovery.submittedOrder')}</dt>
                <dd className="break-words">
                  {uncertainSubmittedOrder
                    .map(
                      (id) =>
                        uncertain.base.values.find((value) => value.id === id)
                          ?.name ?? id,
                    )
                    .join(' · ')}
                </dd>
              </>
            )}
          </dl>
          {latest && (
            <>
              <dl className="grid grid-cols-[minmax(6rem,auto)_1fr] gap-x-3 gap-y-1">
                <dt>{t('recovery.latestVersion')}</dt>
                <dd>{latest.version}</dd>
                <dt>{t('recovery.latestName')}</dt>
                <dd className="break-words">{latest.name}</dd>
                <dt>{t('recovery.latestStatus')}</dt>
                <dd>{t(`values.${latest.status}`)}</dd>
              </dl>
              {latest.values.length > 0 && (
                <ul
                  className="m-0 grid list-none gap-1 border-y border-border py-3 pl-0"
                  aria-label={t('recovery.latestValues')}
                >
                  {latest.values.map((value, index) => (
                    <li key={value.id} className="break-words">
                      {index + 1}. {value.name}{' '}
                      <code className="break-all">{value.code}</code>
                      {' · '}
                      {t(`values.${value.status}`)}
                    </li>
                  ))}
                </ul>
              )}
            </>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              variant="outline"
              disabled={busy}
              onClick={() => void fetchLatest()}
            >
              {t('actions.reconcile')}
            </Button>
            {latest && (
              <>
                <Button
                  variant="outline"
                  disabled={busy}
                  onClick={() => {
                    setReview({
                      base: uncertain.base,
                      latest,
                      description: uncertain.kind,
                    })
                    setUncertain(undefined)
                    setError('')
                  }}
                >
                  {t('actions.reviewCurrent')}
                </Button>
                <Button
                  variant="outline"
                  disabled={busy}
                  onClick={() => void adopt(latest)}
                >
                  {t('actions.acceptCurrent')}
                </Button>
              </>
            )}
          </div>
        </section>
      )}
    </section>
  )
}

function VariantValueRow({
  value,
  index,
  disabled,
  onEdit,
  t,
}: {
  value: VariantValue
  index: number
  disabled: boolean
  onEdit: () => void
  t: (key: string) => string
}) {
  return (
    <li className="flex min-w-0 flex-wrap items-center gap-x-4 gap-y-2 py-3">
      <span className="w-7 shrink-0 text-right text-sm text-muted-foreground tabular-nums">
        {index + 1}
      </span>
      <div className="min-w-0 flex-1">
        <p className="m-0 font-medium break-words">{value.name}</p>
        <p className="mt-1 flex flex-wrap gap-x-3 text-xs text-muted-foreground">
          <code className="break-all">{value.code}</code>
          <span>{t(`values.${value.status}`)}</span>
        </p>
      </div>
      <Button variant="outline" disabled={disabled} onClick={onEdit}>
        {t('actions.edit')}
      </Button>
    </li>
  )
}

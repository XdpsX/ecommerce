import { ownedShopDetailOptions, shopApi, shopKeys } from '../api/shops'
import { useWorkspaceCapabilities } from '../components/useWorkspaceCapabilities'
import { useSession } from '@/features/auth/session'
import { ApiError } from '@/shared/api/client'
import type { Shop, UpdateShop } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { codePointLength, limitCodePoints } from '@/shared/lib/unicode'
import { zodResolver } from '@hookform/resolvers/zod'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useBlocker, useNavigate, useParams } from '@tanstack/react-router'
import type { ChangeEvent } from 'react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'

const profileSchema = z.object({
  name: z
    .string()
    .transform((value) => value.trim().normalize('NFC'))
    .refine((value) => codePointLength(value) > 0, 'nameLength')
    .refine((value) => codePointLength(value) <= 100, 'nameLength'),
  slug: z
    .string()
    .min(1, 'slugInvalid')
    .max(100, 'slugInvalid')
    .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, 'slugInvalid'),
  description: z
    .string()
    .transform((value) => value.trim())
    .refine((value) => codePointLength(value) <= 4000, 'descriptionLength'),
  visibility: z.enum(['PUBLIC', 'PRIVATE']),
})

type ProfileDraft = z.infer<typeof profileSchema>
type Recovery = {
  kind: 'conflict' | 'uncertain'
  original: ProfileDraft
  submitted: ProfileDraft
  latest?: Shop
  readFailed?: boolean
}

function valuesOf(shop: Shop): ProfileDraft {
  return {
    name: shop.name,
    slug: shop.slug,
    description: shop.description ?? '',
    visibility: shop.visibility,
  }
}

function sameValues(left: ProfileDraft, right: ProfileDraft) {
  return (
    left.name === right.name &&
    left.slug === right.slug &&
    left.description === right.description &&
    left.visibility === right.visibility
  )
}

function isUncertain(error: unknown) {
  if (!(error instanceof ApiError)) return true

  return (
    error.status === 0 || [408, 425, 500, 502, 503, 504].includes(error.status)
  )
}

export function ShopProfilePage() {
  const { shopId } = useParams({ from: '/shops/$shopId/profile' })
  const { subject } = useSession()
  const [entry] = useState(() => crypto.randomUUID())
  const query = useQuery(ownedShopDetailOptions(subject, shopId, entry))
  const capabilities = useWorkspaceCapabilities()
  const { t } = useTranslation('shops')

  if (query.isPending || capabilities.isPending)
    return <p role="status">{t('workspace.loading')}</p>
  if (query.isError)
    return (
      <section className="grid gap-3">
        <p role="alert">
          {t(
            query.error instanceof ApiError && query.error.status === 403
              ? 'errors.forbidden'
              : query.error instanceof ApiError && query.error.status === 404
                ? 'workspace.notFound'
                : 'errors.loadFailed',
          )}
        </p>
        <Button className="w-fit" onClick={() => void query.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (capabilities.isError)
    return (
      <section className="grid gap-3">
        <p role="alert">{t('workspace.unavailable')}</p>
        <Button className="w-fit" onClick={() => void capabilities.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )

  return (
    <ShopProfileEditor
      key={`${subject}:${shopId}:${entry}`}
      shop={query.data}
      canWrite={capabilities.data.shopWrite}
      entry={entry}
    />
  )
}

function ShopProfileEditor({
  shop,
  canWrite,
  entry,
}: {
  shop: Shop
  canWrite: boolean
  entry: string
}) {
  const { subject } = useSession()
  const cache = useQueryClient()
  const navigate = useNavigate()
  const { t } = useTranslation('shops')
  const initialSubject = useRef(subject)
  const alive = useRef(true)
  const recoveryRequest = useRef(0)
  const [recovery, setRecovery] = useState<Recovery>()
  const [requestError, setRequestError] = useState('')
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const [writeDenied, setWriteDenied] = useState(false)
  const [accessError, setAccessError] = useState<403 | 404 | null>(null)
  const baseline = useRef({ values: valuesOf(shop), version: shop.version })
  const form = useForm<ProfileDraft>({
    resolver: zodResolver(profileSchema),
    defaultValues: valuesOf(shop),
  })
  const description = useWatch({ control: form.control, name: 'description' })
  const dirty = form.formState.isDirty
  const hasUnsaved = dirty || pending || Boolean(recovery)
  const snapshotIsCurrent = () =>
    alive.current && initialSubject.current === subject

  useEffect(() => {
    alive.current = true

    return () => {
      alive.current = false
    }
  }, [])

  const discardAllowed = useCallback(() => {
    if (!hasUnsaved) return true

    return window.confirm(
      t(
        recovery
          ? 'form.discardRecovery'
          : pending
            ? 'form.pendingLeave'
            : 'form.discardConfirm',
      ),
    )
  }, [hasUnsaved, pending, recovery, t])

  useBlocker({
    shouldBlockFn: () => !discardAllowed(),
    enableBeforeUnload: false,
  })
  useEffect(() => {
    if (!hasUnsaved) return

    return registerNavigationGuard(discardAllowed)
  }, [discardAllowed, hasUnsaved])
  useEffect(() => {
    if (!hasUnsaved) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [hasUnsaved])

  function blockShopRead(status: 403 | 404) {
    recoveryRequest.current++
    setRecovery(undefined)
    setWriteDenied(true)
    setAccessError(status)
    const emptyProfile: ProfileDraft = {
      name: '',
      slug: '',
      description: '',
      visibility: 'PRIVATE',
    }
    baseline.current = { values: emptyProfile, version: 0 }
    form.reset(emptyProfile)
    setRequestError('')
    setSaved(false)
    cache.removeQueries({
      queryKey: ownedShopDetailOptions(subject, shop.id, entry).queryKey,
      exact: true,
    })
    cache.removeQueries({
      queryKey: ['shops', subject, 'owned-list'],
    })
    if (status === 403)
      void cache.invalidateQueries({
        queryKey: shopKeys.workspace(subject),
      })
  }

  async function reconcile(current: Recovery) {
    const request = ++recoveryRequest.current
    try {
      const latest = await shopApi.getOwned(shop.id)
      if (!snapshotIsCurrent() || recoveryRequest.current !== request) return
      cache.setQueryData(
        ownedShopDetailOptions(subject, shop.id, entry).queryKey,
        latest,
      )
      if (
        current.kind === 'uncertain' &&
        sameValues(valuesOf(latest), current.submitted)
      ) {
        baseline.current = { values: valuesOf(latest), version: latest.version }
        form.reset(baseline.current.values)
        setRecovery(undefined)
        setSaved(true)

        return
      }
      setRecovery({ ...current, latest, readFailed: false })
    } catch (error) {
      if (!snapshotIsCurrent() || recoveryRequest.current !== request) return
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        blockShopRead(error.status)

        return
      }
      setRecovery({ ...current, readFailed: true })
    }
  }

  async function submit(
    values: ProfileDraft,
    expectedVersion = baseline.current.version,
  ) {
    if (!canWrite || writeDenied || pending || !snapshotIsCurrent()) return
    const submitted = { ...values }
    const body: UpdateShop = {
      ...submitted,
      description: submitted.description || null,
      expectedVersion,
    }
    setPending(true)
    setRequestError('')
    setSaved(false)
    try {
      const canonical = await shopApi.updateOwned(shop.id, body)
      if (!snapshotIsCurrent()) return
      const canonicalValues = valuesOf(canonical)
      recoveryRequest.current++
      cache.setQueryData(
        ownedShopDetailOptions(subject, shop.id, entry).queryKey,
        canonical,
      )
      baseline.current = { values: canonicalValues, version: canonical.version }
      form.reset(canonicalValues)
      setRecovery(undefined)
      setSaved(true)
      await cache.invalidateQueries({
        queryKey: ['shops', subject, 'owned-list'],
      })
    } catch (error) {
      if (!snapshotIsCurrent()) return
      if (
        error instanceof ApiError &&
        error.status === 409 &&
        error.code === 'SHOP_VERSION_CONFLICT'
      ) {
        const next: Recovery = {
          kind: 'conflict',
          original: baseline.current.values,
          submitted,
        }
        setRecovery(next)
        await reconcile(next)
      } else if (isUncertain(error)) {
        const next: Recovery = {
          kind: 'uncertain',
          original: baseline.current.values,
          submitted,
        }
        setRecovery(next)
        await reconcile(next)
      } else if (error instanceof ApiError) {
        if (error.status === 403) {
          setWriteDenied(true)
          void cache.invalidateQueries({
            queryKey: shopKeys.workspace(subject),
          })
        } else if (error.status === 404) {
          blockShopRead(404)
        }
        if (error.fieldErrors?.length) {
          for (const fieldError of error.fieldErrors) {
            const field =
              fieldError.location === 'body'
                ? fieldError.pointer.split('/').at(-1)
                : fieldError.name
            if (
              field === 'name' ||
              field === 'slug' ||
              field === 'description' ||
              field === 'visibility'
            )
              form.setError(field, { message: `errors.${field}` })
          }
        }
        setRequestError(
          error.code.startsWith('SHOP_')
            ? t(`errors.${error.code}`)
            : error.status === 403
              ? t('errors.forbidden')
              : error.status === 401
                ? t('errors.sessionExpired')
                : t('errors.request'),
        )
      } else {
        setRequestError(t('errors.request'))
      }
    } finally {
      if (snapshotIsCurrent()) setPending(false)
    }
  }

  const retryAfterReview = () => {
    if (!recovery?.latest) return
    if (!window.confirm(t('form.explicitRetryConfirm'))) return
    const accepted = recovery.latest
    recoveryRequest.current++
    baseline.current = {
      values: valuesOf(accepted),
      version: accepted.version,
    }
    setRecovery(undefined)
    void submit(recovery.submitted, accepted.version)
  }
  const fields = ['name', 'slug', 'description', 'visibility'] as const
  const latestValues = recovery?.latest ? valuesOf(recovery.latest) : undefined
  const recoveryValue = (field: (typeof fields)[number], value: string) =>
    field === 'visibility'
      ? t(`values.${value}`)
      : value || t('form.emptyValue')

  const editable = canWrite && !writeDenied
  const descriptionField = form.register('description')

  if (accessError !== null) {
    return (
      <p role="alert">
        {t(accessError === 403 ? 'errors.forbidden' : 'workspace.notFound')}
      </p>
    )
  }

  return (
    <section className="grid gap-5" aria-labelledby="shop-profile-title">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 id="shop-profile-title" className="text-2xl font-semibold">
          {t('workspace.profile')}
        </h1>
        <Button
          type="button"
          variant="outline"
          onClick={() => void navigate({ to: '/shops' })}
        >
          {t('workspace.switch')}
        </Button>
      </div>
      <form
        className="grid gap-5 rounded-lg border border-border bg-card p-5 sm:p-6"
        onSubmit={(event) => {
          void form.handleSubmit((values) => submit(values))(event)
        }}
        noValidate
      >
        <div className="grid gap-4 sm:grid-cols-2">
          <label className="grid gap-1.5 text-sm font-medium">
            {t('fields.name')}
            <input
              className="min-h-11 rounded-md border border-input bg-background px-3 font-normal"
              {...form.register('name')}
              disabled={!editable || pending || Boolean(recovery)}
              aria-invalid={Boolean(form.formState.errors.name)}
            />
            {form.formState.errors.name && (
              <span className="text-sm text-destructive" role="alert">
                {t('errors.nameLength')}
              </span>
            )}
          </label>
          <label className="grid gap-1.5 text-sm font-medium">
            {t('fields.slug')}
            <input
              className="min-h-11 rounded-md border border-input bg-background px-3 font-normal"
              {...form.register('slug')}
              disabled={!editable || pending || Boolean(recovery)}
              aria-invalid={Boolean(form.formState.errors.slug)}
            />
            {form.formState.errors.slug && (
              <span className="text-sm text-destructive" role="alert">
                {t('errors.slugInvalid')}
              </span>
            )}
          </label>
          <label className="grid gap-1.5 text-sm font-medium">
            {t('fields.visibility')}
            <select
              className="min-h-11 rounded-md border border-input bg-background px-3 font-normal"
              {...form.register('visibility')}
              disabled={!editable || pending || Boolean(recovery)}
            >
              <option value="PUBLIC">{t('values.PUBLIC')}</option>
              <option value="PRIVATE">{t('values.PRIVATE')}</option>
            </select>
          </label>
          <label className="grid gap-1.5 text-sm font-medium">
            {t('fields.description')}
            <textarea
              className="min-h-28 resize-y rounded-md border border-input bg-background px-3 py-2 font-normal"
              {...descriptionField}
              onChange={(event: ChangeEvent<HTMLTextAreaElement>) => {
                void descriptionField.onChange(event)
                const value = event.target.value
                if (codePointLength(value) > 4000)
                  form.setValue('description', limitCodePoints(value, 4000), {
                    shouldDirty: true,
                  })
              }}
              disabled={!editable || pending || Boolean(recovery)}
              aria-invalid={Boolean(form.formState.errors.description)}
            />
            <span className="text-xs text-muted-foreground">
              {t('form.descriptionCount', {
                count: codePointLength(description ?? ''),
                max: 4000,
              })}
            </span>
            {form.formState.errors.description && (
              <span className="text-sm text-destructive" role="alert">
                {t('errors.descriptionLength')}
              </span>
            )}
          </label>
        </div>
        <dl className="grid gap-2 border-t border-border pt-4 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-muted-foreground">{t('fields.status')}</dt>
            <dd>{t(`values.${shop.status}`)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">{t('fields.currency')}</dt>
            <dd>{shop.currency}</dd>
          </div>
        </dl>
        {!editable && (
          <p role="status">
            {t(writeDenied ? 'workspace.permissionLost' : 'workspace.readOnly')}
          </p>
        )}
        {requestError && <p role="alert">{requestError}</p>}
        {saved && <p role="status">{t('feedback.updated')}</p>}
        {recovery && (
          <section
            className="border-warning/40 bg-warning/5 grid gap-3 rounded-md border p-4"
            aria-labelledby="profile-recovery-title"
          >
            <h2 id="profile-recovery-title" className="font-semibold">
              {t(
                recovery.kind === 'conflict'
                  ? 'form.conflictTitle'
                  : 'form.uncertainTitle',
              )}
            </h2>
            <p>
              {t(
                recovery.kind === 'conflict'
                  ? 'form.conflictDescription'
                  : 'form.uncertainDescription',
              )}
            </p>
            {recovery.readFailed && (
              <p role="alert">{t('form.reconcileFailed')}</p>
            )}
            {latestValues && (
              <dl className="grid gap-2 text-sm">
                {fields.map((field) => (
                  <div key={field} className="grid gap-1 sm:grid-cols-4">
                    <dt className="font-medium">{t(`fields.${field}`)}</dt>
                    <dd>
                      {t('form.baseValue', {
                        value: recoveryValue(field, recovery.original[field]),
                      })}
                    </dd>
                    <dd>
                      {t('form.latestValue', {
                        value: recoveryValue(field, latestValues[field]),
                      })}
                    </dd>
                    <dd>
                      {t('form.draftValue', {
                        value: recoveryValue(field, recovery.submitted[field]),
                      })}
                    </dd>
                  </div>
                ))}
              </dl>
            )}
            <div className="flex flex-wrap gap-2">
              <Button
                type="button"
                variant="outline"
                onClick={() => void reconcile(recovery)}
              >
                {t('actions.reconcile')}
              </Button>
              {latestValues && !writeDenied && (
                <Button type="button" onClick={retryAfterReview}>
                  {t('actions.reviewRetry')}
                </Button>
              )}
              <Button
                type="button"
                variant="ghost"
                onClick={() => {
                  if (window.confirm(t('form.discardConfirm'))) {
                    recoveryRequest.current++
                    setRecovery(undefined)
                    const accepted = recovery.latest
                    form.reset(
                      accepted ? valuesOf(accepted) : baseline.current.values,
                    )
                    if (accepted) {
                      baseline.current = {
                        values: valuesOf(accepted),
                        version: accepted.version,
                      }
                    }
                  }
                }}
              >
                {t('actions.discard')}
              </Button>
            </div>
          </section>
        )}
        {editable && !recovery && (
          <div className="flex flex-wrap gap-2">
            <Button type="submit" disabled={pending || !dirty}>
              {pending ? t('actions.saving') : t('actions.save')}
            </Button>
            {dirty && (
              <Button
                type="button"
                variant="outline"
                onClick={() => void navigate({ to: '/shops' })}
              >
                {t('actions.cancel')}
              </Button>
            )}
          </div>
        )}
      </form>
    </section>
  )
}

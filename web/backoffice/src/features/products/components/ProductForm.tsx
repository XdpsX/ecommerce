import { productApi } from '../api/products'
import {
  createProductBody,
  normalizeProductDraft,
  type ProductDraft,
  type ProductDraftErrors,
  productDraftOf,
  sameProductDraft,
  updateProductBody,
  validateProductDraft,
} from '../model/productDraft'
import type { ProductSearch } from '../model/productSearch'
import { BrandPicker } from './BrandPicker'
import { CategoryPicker } from './CategoryPicker'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import type { ProductSummary, ProductView } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { registerNavigationGuard } from '@/shared/lib/navigationGuard'
import { codePointLength } from '@/shared/lib/unicode'
import { Link, useBlocker } from '@tanstack/react-router'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Recovery = {
  kind: 'conflict' | 'uncertain'
  original: ProductDraft
  submitted: ProductDraft
  latest?: ProductView | undefined
  candidates?: ProductSummary[] | undefined
  readFailed?: boolean | undefined
}

function uncertain(error: unknown) {
  return (
    !(error instanceof ApiError) || error.status === 0 || error.status >= 500
  )
}

export function ProductForm({
  shopId,
  listSearch,
  product,
  onComplete,
}: {
  shopId: string
  listSearch: ProductSearch
  product?: ProductView
  onComplete: (product: ProductView, created: boolean) => void
}) {
  const { subject } = useSession()
  const capabilities = useWorkspaceCapabilities()
  const { t } = useTranslation('products')
  const [base, setBase] = useState(() => ({
    value: productDraftOf(product),
    version: product?.version ?? 0,
  }))
  const mounted = useRef(false)
  const suggestionRequest = useRef(0)
  const mutationRequest = useRef(0)
  const recoveryRequest = useRef(0)
  const leavingAfterSuccess = useRef(false)
  const aliveSession = useRef({
    subject,
    generation: getSessionGeneration(),
    shopId,
  })
  const [draft, setDraft] = useState(() => productDraftOf(product))
  const [errors, setErrors] = useState<ProductDraftErrors>({})
  const [requestError, setRequestError] = useState('')
  const [pending, setPending] = useState(false)
  const [recovery, setRecovery] = useState<Recovery>()
  const [suggestionPending, setSuggestionPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const [accessError, setAccessError] = useState<403 | 404 | null>(null)
  const [writeDenied, setWriteDenied] = useState(false)
  const dirty = !sameProductDraft(draft, base.value)
  const hasUnsaved = dirty || pending || Boolean(recovery)

  useEffect(() => {
    mounted.current = true

    return () => {
      mounted.current = false
    }
  }, [])

  const isCurrent = () =>
    mounted.current &&
    aliveSession.current.subject === subject &&
    aliveSession.current.shopId === shopId &&
    aliveSession.current.generation === getSessionGeneration()
  const askDiscard = useCallback(
    () =>
      leavingAfterSuccess.current ||
      !hasUnsaved ||
      window.confirm(
        t(recovery ? 'editor.discardRecovery' : 'editor.discardConfirm'),
      ),
    [hasUnsaved, recovery, t],
  )

  useBlocker({ shouldBlockFn: () => !askDiscard(), enableBeforeUnload: false })
  useEffect(() => {
    if (!hasUnsaved) return

    return registerNavigationGuard(askDiscard)
  }, [askDiscard, hasUnsaved])
  useEffect(() => {
    if (!hasUnsaved) return
    const beforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', beforeUnload)

    return () => window.removeEventListener('beforeunload', beforeUnload)
  }, [hasUnsaved])

  const setField = (field: keyof ProductDraft, value: string) => {
    if (pending || recovery) return
    leavingAfterSuccess.current = false
    suggestionRequest.current++
    setSuggestionPending(false)
    setDraft((old) => ({ ...old, [field]: value }))
    setErrors((old) => ({ ...old, [field]: undefined }))
    setRequestError('')
  }

  const suggest = async () => {
    const name = normalizeProductDraft(draft).name
    if (!name || pending || recovery) return
    const token = ++suggestionRequest.current
    const controller = new AbortController()
    setSuggestionPending(true)
    setRequestError('')
    try {
      const result = await productApi.suggestSlug(
        shopId,
        name,
        controller.signal,
      )
      if (
        isCurrent() &&
        token === suggestionRequest.current &&
        !controller.signal.aborted
      ) {
        leavingAfterSuccess.current = false
        setDraft((old) => ({ ...old, slug: result.slug }))
      }
    } catch (error) {
      if (
        isCurrent() &&
        token === suggestionRequest.current &&
        !controller.signal.aborted
      )
        setRequestError(
          uncertain(error)
            ? t('errors.suggestionUncertain')
            : t('errors.suggestionFailed'),
        )
    } finally {
      if (isCurrent() && token === suggestionRequest.current)
        setSuggestionPending(false)
    }
  }

  async function reconcile(next: Recovery) {
    const token = ++recoveryRequest.current
    try {
      if (!product) {
        const result = await productApi.findExactSlug(
          shopId,
          next.submitted.slug,
        )
        if (!isCurrent() || token !== recoveryRequest.current) return
        setRecovery({ ...next, candidates: result.content, readFailed: false })

        return
      }
      const latest = await productApi.get(shopId, product.id)
      if (!isCurrent() || token !== recoveryRequest.current) return
      setRecovery({ ...next, latest, readFailed: false })
    } catch (error) {
      if (!isCurrent() || token !== recoveryRequest.current) return
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        setRecovery({
          ...next,
          latest: undefined,
          candidates: undefined,
          readFailed: true,
        })
        setRequestError(
          error.status === 403
            ? t('errors.readForbidden')
            : t('errors.notFound'),
        )

        return
      }
      setRecovery({ ...next, readFailed: true })
    }
  }

  const submit = async (expectedVersion = base.version, reviewed = false) => {
    if (pending || (recovery && !reviewed)) return
    const validation = validateProductDraft(draft)
    if (Object.keys(validation).length) {
      setErrors(validation)
      const first = Object.keys(validation)[0]
      document.getElementById(`product-${first}`)?.focus()

      return
    }
    const submitted = normalizeProductDraft(draft)
    ++recoveryRequest.current
    const token = ++mutationRequest.current
    setPending(true)
    setRequestError('')
    setSaved(false)
    try {
      const result = product
        ? await productApi.update(
            shopId,
            product.id,
            updateProductBody(submitted, expectedVersion),
          )
        : await productApi.create(shopId, createProductBody(submitted))
      if (!isCurrent() || token !== mutationRequest.current) return
      setBase({ value: productDraftOf(result), version: result.version })
      setDraft(productDraftOf(result))
      setRecovery(undefined)
      setSaved(true)
      leavingAfterSuccess.current = true
      onComplete(result, !product)
    } catch (error) {
      if (!isCurrent() || token !== mutationRequest.current) return
      if (
        error instanceof ApiError &&
        error.code === 'PRODUCT_VERSION_CONFLICT' &&
        product
      ) {
        const next: Recovery = {
          kind: 'conflict',
          original: base.value,
          submitted,
        }
        if (!capabilities.data?.productRead) {
          setRecovery({ ...next, readFailed: true })
          setRequestError(t('errors.conflictNoRead'))
        } else {
          setRecovery(next)
          await reconcile(next)
        }
      } else if (uncertain(error)) {
        const next: Recovery = {
          kind: 'uncertain',
          original: base.value,
          submitted,
        }
        if (!capabilities.data?.productRead) {
          setRequestError(t('errors.uncertainNoRead'))
          setRecovery({ ...next, readFailed: true })
        } else {
          setRecovery(next)
          await reconcile(next)
        }
      } else if (error instanceof ApiError) {
        if (error.status === 403) setWriteDenied(true)
        if (error.status === 404) {
          setAccessError(404)
          const blank = {
            name: '',
            slug: '',
            description: '',
            categoryId: '',
            brandId: '',
          }
          setDraft(blank)
          setBase({ value: blank, version: 0 })
        }
        const code = error.code
        const firstFieldError = error.fieldErrors?.[0]
        const field = firstFieldError
          ? firstFieldError.location === 'body'
            ? firstFieldError.pointer.split('/').at(-1)
            : firstFieldError.name
          : undefined
        if (
          field === 'name' ||
          field === 'slug' ||
          field === 'description' ||
          field === 'categoryId' ||
          field === 'brandId'
        ) {
          setErrors((old) => ({ ...old, [field]: `api.${code}` }))
          document.getElementById(`product-${field}`)?.focus()
        }
        setRequestError(
          t(`errors.api.${code}`, {
            defaultValue:
              error.status === 403
                ? t('errors.writeForbidden')
                : t('errors.requestFailed'),
          }),
        )
      } else setRequestError(t('errors.requestFailed'))
    } finally {
      if (isCurrent() && token === mutationRequest.current) setPending(false)
    }
  }

  const refreshRecovery = () => recovery && void reconcile(recovery)
  const useLatest = () => {
    if (!recovery?.latest) return
    recoveryRequest.current++
    setBase({
      value: productDraftOf(recovery.latest),
      version: recovery.latest.version,
    })
    setDraft(productDraftOf(recovery.latest))
    setRecovery(undefined)
    setErrors({})
    setRequestError('')
  }
  const retryReviewed = () => {
    if (!recovery?.latest || !window.confirm(t('editor.retryConfirm'))) return
    const latest = recovery.latest
    const submitted = recovery.submitted
    recoveryRequest.current++
    setBase({ value: productDraftOf(latest), version: latest.version })
    setRecovery(undefined)
    setDraft(submitted)
    void submit(latest.version, true)
  }

  const canLookup = capabilities.data?.catalogLookupRead ?? false
  const canWrite = capabilities.data?.productWrite ?? false
  const canSubmit = canWrite && (Boolean(product) || canLookup)
  const locked = pending || Boolean(recovery) || writeDenied || !canWrite
  const description = draft.description
  const normalizedDescription = normalizeProductDraft(draft).description
  const fieldLabel = (name: keyof ProductDraft) => t(`fields.${name}`)

  if (accessError)
    return (
      <p role="alert">
        {t(accessError === 403 ? 'errors.readForbidden' : 'errors.notFound')}
      </p>
    )

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="product-editor-title"
    >
      <header className="grid gap-1.5">
        <p className="text-sm text-muted-foreground">
          {t(product ? 'editor.editKicker' : 'editor.createKicker')}
        </p>
        <h1
          id="product-editor-title"
          className="m-0 text-[1.75rem] leading-tight font-[650] tracking-tight break-words max-[47.5rem]:text-[1.5625rem]"
        >
          {t(product ? 'editor.editTitle' : 'editor.createTitle')}
        </h1>
        <p className="m-0 text-sm text-muted-foreground">
          {product?.name ?? t('editor.createDescription')}
        </p>
      </header>
      <form
        className="grid min-w-0 gap-5 rounded-lg border border-border bg-card p-4 sm:p-6"
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <div className="grid min-w-0 gap-4 sm:grid-cols-2">
          <label className="grid min-w-0 gap-1.5 text-sm font-medium">
            {fieldLabel('name')} <span className="text-destructive">*</span>
            <input
              id="product-name"
              className="min-h-11 w-full rounded-md border border-input bg-background px-3 text-sm"
              value={draft.name}
              disabled={locked}
              onChange={(event) => setField('name', event.currentTarget.value)}
              aria-invalid={Boolean(errors.name)}
            />
            {errors.name && (
              <span role="alert" className="text-xs text-destructive">
                {t(`errors.${errors.name}`)}
              </span>
            )}
          </label>
          <label className="grid min-w-0 gap-1.5 text-sm font-medium">
            {fieldLabel('slug')} <span className="text-destructive">*</span>
            <div className="flex min-w-0 flex-wrap gap-2">
              <input
                id="product-slug"
                className="min-h-11 min-w-0 flex-1 rounded-md border border-input bg-background px-3 text-sm"
                value={draft.slug}
                disabled={locked}
                onChange={(event) =>
                  setField('slug', event.currentTarget.value)
                }
                aria-invalid={Boolean(errors.slug)}
              />
              <Button
                type="button"
                variant="outline"
                disabled={
                  locked ||
                  suggestionPending ||
                  !normalizeProductDraft(draft).name
                }
                onClick={() => void suggest()}
              >
                {suggestionPending
                  ? t('editor.suggestingSlug')
                  : t('editor.suggestSlug')}
              </Button>
            </div>
            {errors.slug && (
              <span role="alert" className="text-xs text-destructive">
                {t(`errors.${errors.slug}`)}
              </span>
            )}
          </label>
          <CategoryPicker
            shopId={shopId}
            value={draft.categoryId}
            current={product?.category}
            canLookup={canLookup}
            disabled={locked}
            error={errors.categoryId}
            onChange={(categoryId) => setField('categoryId', categoryId)}
          />
          <BrandPicker
            shopId={shopId}
            value={draft.brandId}
            current={product?.brand ?? undefined}
            canLookup={canLookup}
            disabled={locked}
            onChange={(brandId) => setField('brandId', brandId)}
          />
          <label className="grid min-w-0 gap-1.5 text-sm font-medium sm:col-span-2">
            {fieldLabel('description')}
            <textarea
              id="product-description"
              className="min-h-32 w-full resize-y rounded-md border border-input bg-background px-3 py-2 text-sm"
              value={description}
              disabled={locked}
              onChange={(event) =>
                setField('description', event.currentTarget.value)
              }
              aria-invalid={Boolean(errors.description)}
            />
            <span className="text-xs text-muted-foreground">
              {t('editor.descriptionCount', {
                count: codePointLength(normalizedDescription),
                max: 4000,
              })}
            </span>
            {errors.description && (
              <span role="alert" className="text-xs text-destructive">
                {t(`errors.${errors.description}`)}
              </span>
            )}
          </label>
        </div>
        {product && (
          <p className="m-0 text-xs text-muted-foreground">
            {t('editor.version', { version: base.version })}
          </p>
        )}
        {requestError && (
          <p role="alert" className="m-0 text-sm text-destructive">
            {requestError}
          </p>
        )}
        {writeDenied && (
          <p role="status" className="m-0 text-sm">
            {t('errors.writeForbidden')}
          </p>
        )}
        {!canSubmit && (
          <p role="status" className="m-0 text-sm text-muted-foreground">
            {t('editor.permissionUnavailable')}
          </p>
        )}
        {saved && (
          <p role="status" className="m-0 text-sm">
            {t('editor.saved')}
          </p>
        )}
        {recovery && (
          <section
            className="border-warning/40 bg-warning/5 grid gap-3 rounded-md border p-4"
            aria-labelledby="product-recovery-title"
          >
            <h2
              id="product-recovery-title"
              className="m-0 text-base font-semibold"
            >
              {t(
                recovery.kind === 'conflict'
                  ? 'editor.conflictTitle'
                  : 'editor.uncertainTitle',
              )}
            </h2>
            <p className="m-0 text-sm">
              {t(
                recovery.kind === 'conflict'
                  ? 'editor.conflictDescription'
                  : 'editor.uncertainDescription',
              )}
            </p>
            {recovery.readFailed && (
              <p role="alert" className="m-0 text-sm text-destructive">
                {t('editor.reconcileFailed')}
              </p>
            )}
            {recovery.latest && (
              <dl className="grid gap-2 border-y border-border py-3 text-sm sm:grid-cols-3">
                {(
                  [
                    'name',
                    'slug',
                    'description',
                    'categoryId',
                    'brandId',
                  ] as const
                ).map((field) => (
                  <div key={field} className="min-w-0">
                    <dt className="text-xs font-medium text-muted-foreground">
                      {fieldLabel(field)}
                    </dt>
                    <dd className="m-0 break-words">
                      {t('editor.comparison', {
                        original: recovery.original[field] || t('values.none'),
                        draft: recovery.submitted[field] || t('values.none'),
                        latest:
                          productDraftOf(recovery.latest)[field] ||
                          t('values.none'),
                      })}
                    </dd>
                  </div>
                ))}
              </dl>
            )}
            {recovery.candidates?.map((candidate) => (
              <p className="m-0 text-sm" key={candidate.id}>
                {t('editor.candidate', {
                  name: candidate.name,
                  slug: candidate.slug,
                })}
                {capabilities.data?.productRead && (
                  <Link
                    to="/shops/$shopId/products/$productId"
                    params={{ shopId, productId: candidate.id }}
                    search={listSearch}
                  >
                    {t('editor.inspectCandidate')}
                  </Link>
                )}
              </p>
            ))}
            {recovery.candidates?.length === 0 && (
              <p role="status" className="m-0 text-sm">
                {t('editor.noCandidate')}
              </p>
            )}
            <div className="flex flex-wrap gap-2">
              {capabilities.data?.productRead && (
                <Button
                  type="button"
                  variant="outline"
                  onClick={refreshRecovery}
                >
                  {t('editor.checkCurrent')}
                </Button>
              )}
              {recovery.latest && (
                <Button type="button" variant="outline" onClick={useLatest}>
                  {t('editor.useLatest')}
                </Button>
              )}
              {recovery.latest && (
                <Button
                  type="button"
                  disabled={pending}
                  onClick={retryReviewed}
                >
                  {t('editor.retryReviewed')}
                </Button>
              )}
            </div>
          </section>
        )}
        <div className="flex flex-wrap gap-2 border-t border-border pt-4">
          <Button type="submit" disabled={locked || !canSubmit}>
            {pending ? t('editor.saving') : t('editor.save')}
          </Button>
          <Link
            className="inline-flex min-h-10 items-center rounded-md border border-border px-3.5 text-sm font-medium hover:bg-hover"
            to="/shops/$shopId/products"
            params={{ shopId }}
            search={listSearch}
          >
            {t('actions.cancel')}
          </Link>
        </div>
      </form>
    </section>
  )
}

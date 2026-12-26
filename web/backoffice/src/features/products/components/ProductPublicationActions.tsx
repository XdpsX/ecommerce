import { publicationApi } from '../api/publication'
import { useSession } from '@/features/auth/session'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { ApiError, getSessionGeneration } from '@/shared/api/client'
import type {
  ProductPublicationRequest,
  ProductPublicationView,
} from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

export function ProductPublicationActions({
  shopId,
  productId,
  initial,
}: {
  shopId: string
  productId: string
  initial?: ProductPublicationView
}) {
  const { subject } = useSession()
  const generation = getSessionGeneration()
  const capabilities = useWorkspaceCapabilities()
  const canRead = capabilities.data?.productRead ?? false
  const canWrite = capabilities.data?.productWrite ?? false
  const client = useQueryClient()
  const { t } = useTranslation('products')
  const alive = useRef(true)
  const [checking, setChecking] = useState(false)
  useEffect(() => {
    alive.current = true

    return () => {
      alive.current = false
    }
  }, [])
  const active = () => alive.current && generation === getSessionGeneration()
  const [saved, setSaved] = useState<ProductPublicationView | null>(null)
  const [version, setVersion] = useState('0')
  const [failed, setFailed] = useState<ProductPublicationRequest | null>(null)
  const [latest, setLatest] = useState<ProductPublicationView | null>(null)
  const [message, setMessage] = useState('')
  const current =
    saved && (!initial || saved.version > initial.version) ? saved : initial
  const mutation = useMutation({
    mutationFn: (request: ProductPublicationRequest) =>
      publicationApi.update(shopId, productId, request),
    onSuccess: (result) => {
      if (!active()) return
      setSaved(result)
      setVersion(String(result.version))
      setFailed(null)
      setLatest(null)
      setMessage(t('publication.saved'))
      void client.invalidateQueries({
        queryKey: ['products', generation, subject, shopId],
      })
    },
    onError: (error, request) => {
      if (!active()) return
      if (
        error instanceof ApiError &&
        error.code === 'PRODUCT_PUBLICATION_BLOCKED'
      ) {
        setFailed(null)
        setLatest(null)
        setMessage(t('publication.blockers.NO_ACTIVE_PRICED_SKU'))

        return
      }
      setFailed(request)
      setLatest(null)
      setMessage(t('publication.failed'))
    },
  })
  useBlocker({
    shouldBlockFn: () =>
      Boolean(failed) && !window.confirm(t('publication.leaveConfirm')),
    enableBeforeUnload: Boolean(failed),
  })
  const send = (target: ProductPublicationRequest['publicationStatus']) => {
    if (
      (target === 'ARCHIVED' ||
        (target === 'DRAFT' &&
          (!canRead || current?.publicationStatus === 'PUBLISHED'))) &&
      !window.confirm(
        t(
          target === 'ARCHIVED'
            ? 'publication.confirmArchive'
            : 'publication.confirmUnpublish',
        ),
      )
    )
      return
    mutation.mutate({
      expectedVersion: canRead ? (current?.version ?? 0) : Number(version),
      publicationStatus: target,
    })
  }

  return (
    <section className="grid gap-3" aria-label={t('publication.title')}>
      {current && (
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <span className="rounded-sm bg-muted px-2 py-1 text-xs font-medium">
            {t(`publication.states.${current.publicationStatus}`)}
          </span>
          <span className="text-muted-foreground">
            {t(
              current.effectivelyVisible
                ? 'publication.visible'
                : 'publication.hidden',
            )}
          </span>
          {current.publicationBlockers?.map((code) => (
            <span key={code} className="text-muted-foreground">
              {t(`publication.blockers.${code}`)}
            </span>
          ))}
        </div>
      )}
      {canWrite && (
        <>
          {!canRead && (
            <label className="grid max-w-xs gap-1 text-sm">
              {t('sku.expectedVersion')}
              <input
                type="number"
                min="0"
                step="1"
                value={version}
                disabled={mutation.isPending || Boolean(failed)}
                onChange={(event) => setVersion(event.target.value)}
                className="min-h-10 rounded-md border border-border bg-background px-3"
              />
            </label>
          )}
          <div className="flex flex-wrap gap-2">
            {(!canRead || current?.publicationStatus === 'DRAFT') && (
              <Button
                disabled={
                  mutation.isPending ||
                  Boolean(failed) ||
                  (!canRead && !/^\d+$/.test(version))
                }
                onClick={() => send('PUBLISHED')}
              >
                {t('publication.publish')}
              </Button>
            )}
            {(!canRead || current?.publicationStatus === 'PUBLISHED') && (
              <Button
                variant="outline"
                disabled={
                  mutation.isPending ||
                  Boolean(failed) ||
                  (!canRead && !/^\d+$/.test(version))
                }
                onClick={() => send('DRAFT')}
              >
                {t('publication.unpublish')}
              </Button>
            )}
            {current?.publicationStatus === 'ARCHIVED' && (
              <Button
                variant="outline"
                disabled={mutation.isPending || Boolean(failed)}
                onClick={() => send('DRAFT')}
              >
                {t('publication.restore')}
              </Button>
            )}
            {(!canRead || current?.publicationStatus !== 'ARCHIVED') && (
              <Button
                variant="outline"
                disabled={
                  mutation.isPending ||
                  Boolean(failed) ||
                  (!canRead && !/^\d+$/.test(version))
                }
                onClick={() => send('ARCHIVED')}
              >
                {t('publication.archive')}
              </Button>
            )}
          </div>
        </>
      )}
      {message && (
        <p className="m-0 text-sm" role={failed ? 'alert' : 'status'}>
          {message}
        </p>
      )}
      {failed && canRead && (
        <Button
          className="w-fit"
          variant="outline"
          disabled={mutation.isPending || checking}
          onClick={() => {
            setChecking(true)
            setLatest(null)
            void publicationApi
              .get(shopId, productId)
              .then((result) => {
                if (!active()) return
                setLatest(result)
                setMessage(
                  t(
                    result.publicationStatus === failed.publicationStatus
                      ? 'publication.alreadyApplied'
                      : 'publication.reviewCurrent',
                  ),
                )
              })
              .catch(() => {
                if (active()) setMessage(t('publication.recoveryFailed'))
              })
              .finally(() => {
                if (active()) setChecking(false)
              })
          }}
        >
          {t('sku.checkCurrent')}
        </Button>
      )}
      {latest && failed && canRead && (
        <div className="grid justify-items-start gap-2 rounded-md border border-border p-3 text-sm">
          <p className="m-0">
            {t('publication.comparison', {
              original: failed.expectedVersion,
              target: t(`publication.states.${failed.publicationStatus}`),
              current: t(`publication.states.${latest.publicationStatus}`),
              version: latest.version,
            })}
          </p>
          <div className="flex flex-wrap gap-2">
            <Button
              variant="outline"
              disabled={mutation.isPending}
              onClick={() => {
                setSaved(latest)
                setFailed(null)
                setLatest(null)
                setMessage('')
                void client.invalidateQueries({
                  queryKey: ['products', generation, subject, shopId],
                })
              }}
            >
              {t('editor.useLatest')}
            </Button>
            {canWrite &&
              latest.publicationStatus !== failed.publicationStatus && (
                <Button
                  variant="outline"
                  disabled={mutation.isPending}
                  onClick={() => {
                    if (window.confirm(t('sku.retryConfirm')))
                      mutation.mutate({
                        ...failed,
                        expectedVersion: latest.version,
                      })
                  }}
                >
                  {t('sku.retryReviewed')}
                </Button>
              )}
          </div>
        </div>
      )}
      {failed && !canRead && (
        <Button
          className="w-fit"
          variant="outline"
          onClick={() => {
            setFailed(null)
            setMessage(t('publication.reviewKnownVersion'))
          }}
        >
          {t('publication.reviewKnownVersion')}
        </Button>
      )}
    </section>
  )
}

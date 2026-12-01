import { brandApi, invalidateBrands } from '../api/brands'
import { ApiError } from '@/shared/api/client'
import type { Brand } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

type DeleteOutcome = 'confirm' | 'uncertain' | 'current' | 'missing'

export function BrandDeleteDialog({
  brand,
  onClose,
  onDeleted,
}: {
  brand: Brand
  onClose: () => void
  onDeleted: () => void
}) {
  const { t } = useTranslation('brands')
  const queryClient = useQueryClient()
  const dialog = useRef<HTMLDialogElement>(null)
  const [target, setTarget] = useState<Brand | undefined>(brand)
  const [pending, setPending] = useState(false)
  const [checking, setChecking] = useState(false)
  const [outcome, setOutcome] = useState<DeleteOutcome>('confirm')
  const [error, setError] = useState('')
  useEffect(() => {
    const el = dialog.current
    if (!el) return
    el.showModal()

    return () => el.close()
  }, [])
  useEffect(() => {
    const el = dialog.current
    if (!el) return
    const closeOnBackdrop = (event: MouseEvent) => {
      if (event.target === el && !pending && !checking) onClose()
    }
    el.addEventListener('click', closeOnBackdrop)

    return () => el.removeEventListener('click', closeOnBackdrop)
  }, [checking, onClose, pending])
  const confirm = async () => {
    if (!target || pending) return
    setPending(true)
    setError('')
    try {
      await brandApi.delete(target.id, { expectedVersion: target.version })
      await invalidateBrands(queryClient, target.id)
      toast.success(t('feedback.deleted', { name: target.name }))
      onDeleted()
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 404) {
        setOutcome('missing')
        setError('')
        await invalidateBrands(queryClient, target.id)
        setTarget(undefined)

        return
      }
      if (
        cause instanceof ApiError &&
        cause.code === 'BRAND_VERSION_CONFLICT'
      ) {
        try {
          const latest = await brandApi.get(target.id)
          setTarget(latest)
          setOutcome('current')
          setError(t('form.deleteVersionChanged'))
        } catch (refreshError) {
          if (refreshError instanceof ApiError && refreshError.status === 404) {
            setTarget(undefined)
            setOutcome('missing')
            setError('')
          } else setError(t('delete.reconcileUnavailable'))
        }

        return
      }
      if (cause instanceof ApiError && cause.status === 409) {
        setError(t('delete.deleteConflict'))
        await invalidateBrands(queryClient, target.id)

        return
      }
      if (
        !(cause instanceof ApiError) ||
        cause.status === 0 ||
        cause.status >= 500
      ) {
        setOutcome('uncertain')
        setError('')

        return
      }
      setError(
        cause instanceof ApiError && cause.status === 403
          ? t('errors.forbidden')
          : t('errors.request'),
      )
    } finally {
      setPending(false)
    }
  }

  const reconcile = async () => {
    if (!target || checking || pending) return
    setChecking(true)
    setError('')
    try {
      const current = await brandApi.get(target.id)
      setTarget(current)
      setOutcome('current')
      await invalidateBrands(queryClient, target.id)
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 404) {
        setTarget(undefined)
        setOutcome('missing')
        await invalidateBrands(queryClient, target.id)
      } else setError(t('delete.reconcileUnavailable'))
    } finally {
      setChecking(false)
    }
  }

  return createPortal(
    <dialog
      ref={dialog}
      className="fixed inset-0 m-auto w-[min(32rem,calc(100%-2rem))] rounded-lg border border-border bg-card p-6 text-foreground shadow-[0_1rem_2.5rem_rgb(24_34_31/18%)] backdrop:bg-[rgb(24_34_31/42%)]"
      aria-labelledby="brand-delete-title"
      onCancel={(event) => {
        event.preventDefault()
        if (!pending && !checking) onClose()
      }}
    >
      <h2 id="brand-delete-title" className="m-0 text-lg font-semibold">
        {t('delete.title')}
      </h2>
      {target ? (
        <p className="my-3 text-sm text-muted-foreground">
          {t('delete.confirm', { name: target.name })}{' '}
          {t('delete.version', { version: target.version })}
        </p>
      ) : (
        <p className="my-3 text-sm text-muted-foreground">
          {t(
            outcome === 'missing'
              ? 'delete.missingUnconfirmed'
              : 'delete.removed',
          )}
        </p>
      )}
      {outcome === 'uncertain' && (
        <section className="grid gap-2" aria-live="polite">
          <p className="my-2 text-sm text-muted-foreground">
            {t('delete.uncertain')}
          </p>
          <Button
            type="button"
            variant="outline"
            onClick={() => void reconcile()}
            disabled={pending || checking}
          >
            {checking ? t('actions.checking') : t('actions.reconcile')}
          </Button>
        </section>
      )}
      {outcome === 'current' && target && (
        <p className="my-2 text-sm text-muted-foreground" role="status">
          {t('delete.currentExists', {
            name: target.name,
            version: target.version,
          })}
        </p>
      )}
      {error && (
        <p
          role="alert"
          className="rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3 py-2 text-sm text-destructive"
        >
          {error}
        </p>
      )}
      <footer className="mt-5 flex justify-end gap-3">
        <Button
          type="button"
          variant="outline"
          onClick={onClose}
          disabled={pending || checking}
        >
          {t('actions.cancel')}
        </Button>
        {target && outcome !== 'uncertain' && outcome !== 'missing' && (
          <Button
            type="button"
            variant="destructive"
            onClick={() => void confirm()}
            disabled={pending || checking}
          >
            {pending ? t('actions.deleting') : t('actions.delete')}
          </Button>
        )}
      </footer>
    </dialog>,
    document.body,
  )
}

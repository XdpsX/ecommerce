import { Button } from '@/shared/components/ui/button'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'

type CategoryDeleteDialogProps = {
  open: boolean
  categoryName: string
  pending: boolean
  errorMessage?: string
  onCancel: () => void
  onConfirm: () => void
}

export function CategoryDeleteDialog({
  open,
  categoryName,
  pending,
  errorMessage,
  onCancel,
  onConfirm,
}: CategoryDeleteDialogProps) {
  const { t } = useTranslation('categories')
  const dialog = useRef<HTMLDialogElement>(null)
  const cancelButton = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    if (open && !element.open) {
      element.showModal()
      cancelButton.current?.focus()
    }
    if (!open && element.open) element.close()
  }, [open])

  return (
    <dialog
      ref={dialog}
      className="fixed inset-0 m-0 h-dvh max-h-none w-screen max-w-none place-items-center overflow-auto border-0 bg-transparent p-0 text-foreground backdrop:bg-[rgb(24_34_31_/_42%)] open:grid"
      aria-labelledby="category-delete-title"
      aria-describedby="category-delete-description"
      onCancel={(event) => {
        event.preventDefault()
        if (!pending) onCancel()
      }}
    >
      <div className="m-4 grid w-[min(calc(100vw-2rem),34rem)] gap-4 rounded-xl border border-border bg-card p-6 shadow-[0_1rem_2.5rem_rgb(24_34_31_/_18%)]">
        <h2 id="category-delete-title" className="m-0 text-lg font-semibold">
          {t('delete.title')}
        </h2>
        <p id="category-delete-description" className="m-0 text-sm">
          {t('delete.confirm', { name: categoryName })}
        </p>
        {errorMessage && (
          <p className="m-0 text-sm text-destructive" role="alert">
            {errorMessage}
          </p>
        )}
        <footer className="flex items-center justify-end gap-3 border-t border-border pt-3.5">
          <Button
            type="button"
            variant="secondary"
            disabled={pending}
            ref={cancelButton}
            onClick={onCancel}
          >
            {t('actions.cancel')}
          </Button>
          <Button
            type="button"
            variant="destructive"
            disabled={pending}
            onClick={onConfirm}
          >
            {pending ? t('actions.deleting') : t('actions.delete')}
          </Button>
        </footer>
      </div>
    </dialog>
  )
}

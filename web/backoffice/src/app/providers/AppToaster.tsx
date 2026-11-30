import { useSession } from '@/features/auth'
import { type CSSProperties, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { toast, Toaster } from 'sonner'

export function AppToaster() {
  const { subject } = useSession()
  const { t } = useTranslation('common')
  useEffect(() => {
    toast.dismiss()

    return () => {
      toast.dismiss()
    }
  }, [subject])

  return (
    <Toaster
      position="top-right"
      closeButton
      richColors
      duration={5000}
      containerAriaLabel={t('notifications.label')}
      toastOptions={{ closeButtonAriaLabel: t('notifications.close') }}
      style={
        {
          '--normal-bg': 'var(--card)',
          '--normal-text': 'var(--foreground)',
          '--normal-border': 'var(--border)',
          '--success-bg': 'var(--accent)',
          '--success-text': 'var(--primary)',
          '--success-border': 'var(--border)',
          fontFamily: 'inherit',
        } as CSSProperties
      }
    />
  )
}

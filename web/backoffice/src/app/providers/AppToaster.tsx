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
          '--success-bg': 'var(--success-ground)',
          '--success-text': 'var(--success)',
          '--success-border':
            'color-mix(in srgb, var(--success) 24%, var(--success-ground))',
          '--error-bg': 'var(--error-ground)',
          '--error-text': 'var(--error)',
          '--error-border':
            'color-mix(in srgb, var(--error) 24%, var(--error-ground))',
          '--warning-bg': 'var(--warning-ground)',
          '--warning-text': 'var(--warning)',
          '--warning-border':
            'color-mix(in srgb, var(--warning) 24%, var(--warning-ground))',
          fontFamily: 'inherit',
        } as CSSProperties
      }
    />
  )
}

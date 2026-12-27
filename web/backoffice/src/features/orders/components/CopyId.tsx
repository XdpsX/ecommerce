import { Button } from '@/shared/components/ui/button'
import { Copy } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'

export function CopyId({ id }: { id: string }) {
  const { t } = useTranslation('orders')
  const [message, setMessage] = useState('')
  async function copy() {
    try {
      await navigator.clipboard.writeText(id)
      setMessage('copied')
    } catch {
      setMessage('copyFailed')
    }
  }

  return (
    <>
      <Button
        variant="ghost"
        aria-label={t('copy', { id })}
        onClick={() => void copy()}
      >
        <Copy aria-hidden="true" />
      </Button>
      {message && <p role="status">{t(message)}</p>}
    </>
  )
}

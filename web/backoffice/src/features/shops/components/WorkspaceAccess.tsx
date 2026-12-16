import { useWorkspaceCapabilities } from './useWorkspaceCapabilities'
import type { WorkspaceCapabilities } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import { Navigate } from '@tanstack/react-router'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

export function WorkspaceAccess({
  capability,
  children,
}: {
  capability: keyof WorkspaceCapabilities | (keyof WorkspaceCapabilities)[]
  children: ReactNode
}) {
  const query = useWorkspaceCapabilities()
  const { t } = useTranslation('shops')

  if (query.isPending) return <p role="status">{t('workspace.loading')}</p>
  if (query.isError)
    return (
      <section aria-labelledby="workspace-error-title" className="grid gap-3">
        <h1 id="workspace-error-title" className="text-2xl font-semibold">
          {t('workspace.unavailableTitle')}
        </h1>
        <p role="alert">{t('workspace.unavailable')}</p>
        <Button className="w-fit" onClick={() => void query.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  const allowed = Array.isArray(capability)
    ? capability.every((item) => query.data[item])
    : query.data[capability]
  if (!allowed)
    return (
      <section className="grid gap-2">
        <h1 className="text-2xl font-semibold">{t('workspace.deniedTitle')}</h1>
        <p role="status">{t('workspace.denied')}</p>
      </section>
    )

  return children
}

export function DefaultWorkspaceRoute({ children }: { children: ReactNode }) {
  const query = useWorkspaceCapabilities()
  const { t } = useTranslation('shops')

  if (query.isPending) return <p role="status">{t('workspace.loading')}</p>
  if (query.isError)
    return (
      <section className="grid gap-3">
        <p role="alert">{t('workspace.unavailable')}</p>
        <Button className="w-fit" onClick={() => void query.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (query.data.platform) return children
  if (query.data.shopRead) return <Navigate to="/shops" replace />

  return (
    <section className="grid gap-2">
      <h1 className="text-2xl font-semibold">{t('workspace.deniedTitle')}</h1>
      <p role="status">{t('workspace.denied')}</p>
    </section>
  )
}

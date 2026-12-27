import { ownedShopDetailOptions, ownedShopListOptions } from '../api/shops'
import { useWorkspaceCapabilities } from './useWorkspaceCapabilities'
import { useSession } from '@/features/auth/session'
import { Button } from '@/shared/components/ui/button'
import { cn } from '@/shared/utils'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate, useRouterState } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

export function WorkspaceSwitcher({
  collapsed = false,
}: {
  collapsed?: boolean
}) {
  const capabilities = useWorkspaceCapabilities()
  const { subject } = useSession()
  const location = useRouterState({ select: (state) => state.location })
  const navigate = useNavigate()
  const cache = useQueryClient()
  const { t } = useTranslation('shops')
  const [page, setPage] = useState(0)
  const [entry] = useState(() => crypto.randomUUID())
  const [selectionError, setSelectionError] = useState(false)
  const selectionGeneration = useRef(0)
  const currentShopId = location.pathname.match(
    /^\/shops\/([^/]+)\/(?:profile|(?:products|inventory|orders|after-sales)(?:\/|$))/,
  )?.[1]
  const list = useQuery({
    ...ownedShopListOptions(subject, page, 20),
    enabled: Boolean(subject && capabilities.data?.shopRead),
  })
  const currentShop = useQuery({
    ...ownedShopDetailOptions(subject, currentShopId ?? '', entry),
    enabled: Boolean(subject && capabilities.data?.shopRead && currentShopId),
  })

  useEffect(() => {
    selectionGeneration.current++
  }, [location.pathname, subject])

  if (capabilities.isPending || capabilities.isError || !capabilities.data)
    return null

  const currentId =
    currentShopId &&
    !currentShop.isFetching &&
    !currentShop.isError &&
    currentShop.data?.id === currentShopId
      ? currentShop.data.id
      : ''

  async function select(value: string) {
    const generation = ++selectionGeneration.current
    const selectedSubject = subject
    setSelectionError(false)
    if (value === 'platform') {
      await navigate({ to: '/' })

      return
    }
    if (value === 'shops') {
      await navigate({ to: '/shops' })

      return
    }
    const selected = list.data?.content.find((shop) => shop.id === value)
    if (!selected) return
    try {
      await cache.query({
        ...ownedShopDetailOptions(subject, selected.id, crypto.randomUUID()),
        retry: false,
      })
      if (
        generation !== selectionGeneration.current ||
        selectedSubject !== subject
      )
        return
      await navigate({
        to: '/shops/$shopId/profile',
        params: { shopId: selected.id },
      })
    } catch {
      if (generation !== selectionGeneration.current) return
      setSelectionError(true)
      await cache.invalidateQueries({ queryKey: ['workspace', subject] })
    }
  }

  return (
    <section className="grid gap-2 border-b border-border pb-4">
      <label
        className={cn(
          'px-3 text-xs font-medium text-muted-foreground',
          collapsed && 'sr-only',
        )}
        htmlFor="workspace-switcher"
      >
        {t('workspace.switcherLabel')}
      </label>
      <select
        id="workspace-switcher"
        aria-label={t('workspace.switcherLabel')}
        className={cn(
          'min-h-11 w-full min-w-0 rounded-md border border-input bg-card px-3 text-sm text-foreground focus-visible:outline-3 focus-visible:outline-ring/30',
          collapsed && 'px-1.5 text-xs',
        )}
        value={
          currentId ||
          (location.pathname.startsWith('/shops')
            ? 'shops'
            : capabilities.data.platform
              ? 'platform'
              : 'shops')
        }
        onChange={(event) => void select(event.currentTarget.value)}
      >
        {capabilities.data.platform && (
          <option value="platform">{t('workspace.platform')}</option>
        )}
        {capabilities.data.shopRead && (
          <option value="shops">{t('workspace.allShops')}</option>
        )}
        {currentId &&
          !list.data?.content.some((shop) => shop.id === currentId) && (
            <option value={currentId}>{currentShop.data?.name}</option>
          )}
        {list.data?.content.map((shop) => (
          <option key={shop.id} value={shop.id}>
            {shop.name}
          </option>
        ))}
      </select>
      {currentShopId && currentShop.isError && (
        <p className="px-3 text-xs text-destructive" role="status">
          {t('workspace.contextUnavailable')}
        </p>
      )}
      {selectionError && (
        <p className="px-3 text-xs text-destructive" role="alert">
          {t('workspace.verifyFailed')}
        </p>
      )}
      {capabilities.data.shopRead && list.data && list.data.totalPages > 1 && (
        <div className="flex items-center justify-between px-1 text-xs">
          <Button
            variant="ghost"
            size="sm"
            disabled={page === 0}
            onClick={() => setPage((value) => value - 1)}
          >
            {t('actions.previous')}
          </Button>
          <span>
            {t('workspace.page', {
              page: page + 1,
              pages: list.data.totalPages,
            })}
          </span>
          <Button
            variant="ghost"
            size="sm"
            disabled={page + 1 >= list.data.totalPages}
            onClick={() => setPage((value) => value + 1)}
          >
            {t('actions.next')}
          </Button>
        </div>
      )}
    </section>
  )
}

import { ownedShopDetailOptions, ownedShopListOptions } from '../api/shops'
import { useSession } from '@/features/auth/session'
import { Button } from '@/shared/components/ui/button'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

const pageSize = 20

export function ShopWorkspacePage() {
  const { subject } = useSession()
  const [page, setPage] = useState(0)
  const [entry] = useState(() => crypto.randomUUID())
  const [selectedId, setSelectedId] = useState<string>()
  const [failedId, setFailedId] = useState<string>()
  const selectionGeneration = useRef(0)
  const alive = useRef(true)
  const list = useQuery(ownedShopListOptions(subject, page, pageSize))
  const onlyShopId =
    list.data?.totalElements === 1 ? list.data.content[0]?.id : undefined
  const verification = useQuery({
    ...ownedShopDetailOptions(subject, onlyShopId ?? '', entry),
    enabled: Boolean(onlyShopId),
    retry: false,
  })
  const cache = useQueryClient()
  const navigate = useNavigate()
  const { t } = useTranslation('shops')

  useEffect(() => {
    alive.current = true

    return () => {
      alive.current = false
    }
  }, [])

  useEffect(() => {
    const id = onlyShopId
    if (!id || verification.data?.id !== id) return
    void navigate({
      to: '/shops/$shopId/profile',
      params: { shopId: id },
      replace: true,
    })
  }, [navigate, onlyShopId, verification.data])

  async function openShop(id: string) {
    const generation = ++selectionGeneration.current
    setSelectedId(id)
    setFailedId(undefined)
    try {
      await cache.query({
        ...ownedShopDetailOptions(subject, id, crypto.randomUUID()),
        retry: false,
      })
      if (!alive.current || generation !== selectionGeneration.current) return
      await navigate({ to: '/shops/$shopId/profile', params: { shopId: id } })
    } catch {
      if (!alive.current || generation !== selectionGeneration.current) return
      setSelectedId(undefined)
      setFailedId(id)
    }
  }

  if (list.isPending) return <p role="status">{t('workspace.loading')}</p>
  if (list.isError)
    return (
      <section className="grid gap-3">
        <h1 className="text-2xl font-semibold">{t('workspace.title')}</h1>
        <p role="alert">{t('workspace.loadFailed')}</p>
        <Button className="w-fit" onClick={() => void list.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )
  if (list.data.totalElements === 0)
    return (
      <section className="grid gap-2">
        <h1 className="text-2xl font-semibold">{t('workspace.title')}</h1>
        <p>{t('workspace.empty')}</p>
      </section>
    )
  if (onlyShopId) {
    if (verification.isError)
      return (
        <section className="grid gap-3">
          <h1 className="text-2xl font-semibold">{t('workspace.title')}</h1>
          <p role="alert">{t('workspace.verifyFailed')}</p>
          <Button className="w-fit" onClick={() => void verification.refetch()}>
            {t('actions.retry')}
          </Button>
        </section>
      )

    return <p role="status">{t('workspace.loading')}</p>
  }

  return (
    <section aria-labelledby="shop-workspace-title" className="grid gap-4">
      <h1 id="shop-workspace-title" className="text-2xl font-semibold">
        {t('workspace.choose')}
      </h1>
      <ul className="grid gap-3 p-0">
        {list.data.content.map((shop) => (
          <li key={shop.id}>
            <Button
              className="h-auto min-h-14 w-full justify-start px-4 py-3 text-left whitespace-normal"
              disabled={selectedId === shop.id}
              variant="outline"
              onClick={() => void openShop(shop.id)}
            >
              <span className="grid gap-1">
                <span>{shop.name}</span>
                <span className="text-xs text-muted-foreground">
                  {shop.slug}
                </span>
              </span>
            </Button>
          </li>
        ))}
      </ul>
      {selectedId && <p role="status">{t('workspace.verifying')}</p>}
      {failedId && (
        <div className="grid justify-items-start gap-2">
          <p role="alert">{t('workspace.verifyFailed')}</p>
          <Button onClick={() => void openShop(failedId)}>
            {t('actions.retry')}
          </Button>
        </div>
      )}
      {list.data.totalPages > 1 && (
        <nav
          aria-label={t('workspace.pagination')}
          className="flex items-center justify-between"
        >
          <Button
            variant="outline"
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
            variant="outline"
            disabled={page + 1 >= list.data.totalPages}
            onClick={() => setPage((value) => value + 1)}
          >
            {t('actions.next')}
          </Button>
        </nav>
      )}
    </section>
  )
}

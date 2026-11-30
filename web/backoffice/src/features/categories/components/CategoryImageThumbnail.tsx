import { mediaApi } from '@/features/media'
import { useQuery } from '@tanstack/react-query'
import { ImageIcon, ImageOff } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type CategoryImageThumbnailProps = {
  assetId?: string | null | undefined
}

export function CategoryImageThumbnail({
  assetId,
}: CategoryImageThumbnailProps) {
  const { t } = useTranslation('categories')
  const container = useRef<HTMLDivElement>(null)
  const [visible, setVisible] = useState(
    () => typeof IntersectionObserver === 'undefined',
  )
  const [retried, setRetried] = useState(false)
  const [failed, setFailed] = useState(false)
  const [retrying, setRetrying] = useState(false)
  const key = ['media', 'download-link', assetId, 'CATEGORY_THUMBNAIL'] as const
  const link = useQuery({
    queryKey: key,
    queryFn: ({ signal }) =>
      mediaApi.downloadLink(assetId!, signal, 'CATEGORY_THUMBNAIL'),
    enabled: Boolean(assetId && visible),
    staleTime: 30_000,
    gcTime: 60_000,
    retry: false,
    refetchOnWindowFocus: false,
  })

  useEffect(() => {
    const target = container.current
    if (!target) return
    if (typeof IntersectionObserver === 'undefined') return
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry?.isIntersecting) {
          setVisible(true)
          observer.disconnect()
        }
      },
      { rootMargin: '120px' },
    )
    observer.observe(target)

    return () => observer.disconnect()
  }, [])

  const source = link.data?.url
  const failure = Boolean(link.isError || failed)

  const refreshExpiredLink = async () => {
    if (retried || !assetId) {
      setFailed(true)

      return
    }
    setRetried(true)
    setRetrying(true)
    setFailed(false)
    const refreshed = await link.refetch()
    setRetrying(false)
    setFailed(!refreshed.data || refreshed.data.url === source)
  }

  return (
    <div
      ref={container}
      className="grid size-10 shrink-0 place-items-center overflow-hidden rounded-sm border border-border bg-muted text-[0.625rem] text-muted-foreground"
      aria-label={t('image.thumbnail')}
    >
      {source && !failure && !retrying ? (
        <img
          className="size-full object-cover"
          src={source}
          alt={t('image.thumbnailAlt')}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => {
            void refreshExpiredLink()
          }}
        />
      ) : assetId && retrying ? (
        <span role="status" aria-label={t('image.loadingPreview')}>
          …
        </span>
      ) : assetId && failure ? (
        <ImageOff
          className="size-5"
          role="img"
          aria-label={t('image.unavailable')}
        />
      ) : assetId && visible ? (
        <span role="status" aria-label={t('image.loadingPreview')}>
          …
        </span>
      ) : (
        <ImageIcon
          className="size-5"
          role="img"
          aria-label={t('image.noPreview')}
        />
      )}
    </div>
  )
}

import { mediaApi } from '../api/media'
import { useQuery } from '@tanstack/react-query'
import { ImageIcon, ImageOff } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'

export function MediaImageThumbnail({
  assetId,
  label,
  alt,
  unavailable,
  loading,
  empty,
  fit = 'cover',
}: {
  assetId?: string | null | undefined
  label: string
  alt: string
  unavailable: string
  loading: string
  empty: string
  fit?: 'cover' | 'contain'
}) {
  const container = useRef<HTMLDivElement>(null)
  const [visible, setVisible] = useState(
    () => typeof IntersectionObserver === 'undefined',
  )
  const [retried, setRetried] = useState(false)
  const [failed, setFailed] = useState(false)
  const [retrying, setRetrying] = useState(false)
  const link = useQuery({
    queryKey: ['media', 'download-link', assetId, 'CATEGORY_THUMBNAIL'],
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
    if (!target || typeof IntersectionObserver === 'undefined') return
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
  const fitClass = fit === 'contain' ? 'object-contain' : 'object-cover'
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
      aria-label={label}
    >
      {source && !failure && !retrying ? (
        <img
          className={`size-full ${fitClass}`}
          src={source}
          alt={alt}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => void refreshExpiredLink()}
        />
      ) : assetId && retrying ? (
        <span role="status" aria-label={loading}>
          …
        </span>
      ) : assetId && failure ? (
        <ImageOff className="size-5" role="img" aria-label={unavailable} />
      ) : assetId && visible ? (
        <span role="status" aria-label={loading}>
          …
        </span>
      ) : (
        <ImageIcon className="size-5" role="img" aria-label={empty} />
      )}
    </div>
  )
}

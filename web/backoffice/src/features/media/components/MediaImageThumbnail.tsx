import type { PublicMediaImage } from '@/shared/api/generated/model'
import { ImageIcon, ImageOff, LoaderCircle } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'

export function MediaImageThumbnail({
  image,
  label,
  alt,
  unavailable,
  loading,
  empty,
  fit = 'cover',
}: {
  image?: PublicMediaImage | null | undefined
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
  const [failedSource, setFailedSource] = useState<string>()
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

  const source = image?.thumbnailUrl
  const failed = Boolean(source && failedSource === source)
  const fitClass = fit === 'contain' ? 'object-contain' : 'object-cover'

  return (
    <div
      ref={container}
      className="grid size-10 shrink-0 place-items-center overflow-hidden rounded-sm border border-border bg-muted text-[0.625rem] text-muted-foreground"
      aria-label={label}
    >
      {source && visible && !failed ? (
        <img
          className={`size-full ${fitClass}`}
          src={source}
          alt={alt}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setFailedSource(source)}
        />
      ) : image && !visible ? (
        <LoaderCircle
          className="size-4 animate-spin"
          role="status"
          aria-label={loading}
        />
      ) : image && failed ? (
        <ImageOff className="size-5" role="img" aria-label={unavailable} />
      ) : image ? (
        <ImageOff className="size-5" role="img" aria-label={unavailable} />
      ) : (
        <ImageIcon className="size-5" role="img" aria-label={empty} />
      )}
    </div>
  )
}

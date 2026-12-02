import { MediaImageThumbnail } from '@/features/media'
import { useTranslation } from 'react-i18next'

export function CategoryImageThumbnail({
  assetId,
}: {
  assetId?: string | null | undefined
}) {
  const { t } = useTranslation('categories')

  return (
    <MediaImageThumbnail
      assetId={assetId}
      label={t('image.thumbnail')}
      alt={t('image.thumbnailAlt')}
      unavailable={t('image.unavailable')}
      loading={t('image.loadingPreview')}
      empty={t('image.noPreview')}
    />
  )
}

import { MediaImageThumbnail } from '@/features/media'
import type { PublicMediaImage } from '@/shared/api/generated/model'
import { useTranslation } from 'react-i18next'

export function CategoryImageThumbnail({
  image,
}: {
  image?: PublicMediaImage | null | undefined
}) {
  const { t } = useTranslation('categories')

  return (
    <MediaImageThumbnail
      image={image}
      label={t('image.thumbnail')}
      alt={t('image.thumbnailAlt')}
      unavailable={t('image.unavailable')}
      loading={t('image.loadingPreview')}
      empty={t('image.noPreview')}
    />
  )
}

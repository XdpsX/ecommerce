import type { MediaImageCopy } from '@/features/media'
import { MediaImageField } from '@/features/media'
import type { PublicMediaImage } from '@/shared/api/generated/model'
import { useTranslation } from 'react-i18next'

type ImageAction = 'KEEP' | 'SET' | 'REMOVE'
type CategoryImageFieldProps = {
  savedAssetId?: string | null
  savedImage?: PublicMediaImage | null
  action: ImageAction
  selectedAssetId?: string
  onSet: (id: string) => void
  onRemove: () => void
  onKeep: () => void
  onWorkflowChange?: (pending: boolean, recoveryAvailable: boolean) => void
}

export function CategoryImageField(props: CategoryImageFieldProps) {
  const { t } = useTranslation('categories')
  const copy: MediaImageCopy = {
    title: t('image.title'),
    optional: t('image.optional'),
    helper: t('image.helper'),
    previewAlt: t('image.previewAlt'),
    placeholder: t('image.placeholder'),
    noPreview: t('image.noPreview'),
    unavailable: t('image.unavailable'),
    chooseFile: t('image.chooseFile'),
    upload: t('image.upload'),
    replace: t('image.replace'),
    remove: t('image.remove'),
    keepCurrent: t('image.keepCurrent'),
    cancelUpload: t('image.cancelUpload'),
    unavailableForUpload: t('image.unavailableForUpload'),
    compatibility: t('image.compatibility'),
    direct: t('image.direct'),
    compatibilityUnavailable: t('image.compatibilityUnavailable'),
    clearFailedUpload: t('image.clearFailedUpload'),
    phases: {
      preparing: t('image.phases.preparing'),
      uploading: t('image.phases.uploading'),
      verifying: t('image.phases.verifying'),
    },
    resumeVerification: t('image.resumeVerification'),
    removalPending: t('image.removalPending'),
    readyToSave: t('image.readyToSave'),
    errors: Object.fromEntries(
      [
        'unsupportedFile',
        'fileTooLarge',
        'stillProcessing',
        'intentExpired',
        'invalidInstruction',
        'forbidden',
        'sessionExpired',
        'quota',
        'unavailable',
        'cancelled',
        'uploadFailed',
        'REJECTED',
        'EXPIRED',
        'UNAVAILABLE',
        'DELETED',
        'NOT_FOUND',
        'RETRYABLE',
        'INPUT_POLICY_REJECTED',
        'OUTPUT_LIMIT_EXCEEDED',
        'PROVIDER_IDENTITY_MISMATCH',
        'UNSUPPORTED_INPUT',
      ].map((key) => [key, t(`image.errors.${key}`)]),
    ),
  }

  return <MediaImageField id="category-image" copy={copy} {...props} />
}

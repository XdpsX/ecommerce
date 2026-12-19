import {
  completeMediaUploadIntents,
  completeShopMediaUploadIntents,
  createMediaUploadIntents,
  createShopMediaUploadIntents,
  getMediaUploadIntentStatuses,
  getShopMediaUploadIntentStatuses,
  uploadMediaCompatibility,
} from '@/shared/api/generated/backoffice'
import type {
  CreateUploadIntentBatch,
  CreateUploadIntentBatchResult,
  MediaAsset,
  PublicMediaImage,
  UploadIntentBatchResult,
  UploadIntentInstruction,
} from '@/shared/api/generated/model'

export type MediaScope = { kind: 'PLATFORM' } | { kind: 'SHOP'; shopId: string }

export const platformMediaScope: MediaScope = { kind: 'PLATFORM' }

export const mediaApi = {
  createIntents: (
    scope: MediaScope,
    body: CreateUploadIntentBatch,
    signal?: AbortSignal,
  ): Promise<CreateUploadIntentBatchResult> =>
    scope.kind === 'SHOP'
      ? createShopMediaUploadIntents(scope.shopId, body, undefined, signal)
      : createMediaUploadIntents(body, undefined, signal),
  complete: (
    scope: MediaScope,
    intentIds: string[],
    signal?: AbortSignal,
  ): Promise<UploadIntentBatchResult> =>
    scope.kind === 'SHOP'
      ? completeShopMediaUploadIntents(
          scope.shopId,
          { intentIds },
          undefined,
          signal,
        )
      : completeMediaUploadIntents({ intentIds }, undefined, signal),
  status: (
    scope: MediaScope,
    intentIds: string[],
    signal?: AbortSignal,
  ): Promise<UploadIntentBatchResult> =>
    scope.kind === 'SHOP'
      ? getShopMediaUploadIntentStatuses(
          scope.shopId,
          { intentIds },
          undefined,
          signal,
        )
      : getMediaUploadIntentStatuses({ intentIds }, undefined, signal),
  uploadCompatibility: (
    file: File,
    signal?: AbortSignal,
  ): Promise<MediaAsset> =>
    uploadMediaCompatibility({ file }, undefined, signal),
}

export type { PublicMediaImage, UploadIntentInstruction }

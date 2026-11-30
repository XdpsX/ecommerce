import { apiClient } from '@/shared/api/client'
import {
  completeMediaUploadIntents,
  createMediaDownloadLink,
  createMediaUploadIntents,
  getMediaUploadIntentStatuses,
} from '@/shared/api/generated/backoffice'
import type {
  CreateUploadIntentBatch,
  UploadIntentBatchResult,
  UploadIntentInstruction,
} from '@/shared/api/generated/model'
import type { DownloadLink } from '@/shared/api/generated/model'

export const mediaApi = {
  createIntents: (body: CreateUploadIntentBatch, signal?: AbortSignal) =>
    createMediaUploadIntents(body, undefined, signal),
  complete: (intentIds: string[], signal?: AbortSignal) =>
    completeMediaUploadIntents({ intentIds }, undefined, signal),
  status: (
    intentIds: string[],
    signal?: AbortSignal,
  ): Promise<UploadIntentBatchResult> =>
    getMediaUploadIntentStatuses({ intentIds }, undefined, signal),
  downloadLink: (
    id: string,
    signal?: AbortSignal,
    variant?: 'CATEGORY_THUMBNAIL' | 'CATEGORY_PREVIEW',
  ) =>
    variant
      ? apiClient<DownloadLink>({
          url: `/api/media/admin/media/${id}/download-link`,
          method: 'POST',
          params: { variant },
          signal,
        })
      : createMediaDownloadLink(id, undefined, signal),
}

export type { UploadIntentInstruction }

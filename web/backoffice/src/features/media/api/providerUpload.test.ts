import type { UploadIntentInstruction } from './media'
import { uploadImageBytes, validateUploadInstruction } from './providerUpload'
import { afterEach, describe, expect, it, vi } from 'vitest'

const instruction: UploadIntentInstruction = {
  clientFileId: 'client-file',
  intentId: 'intent-id',
  uploadUrl: 'https://api.cloudinary.com/v1_1/test-cloud/image/upload',
  fields: {
    api_key: 'public-key',
    signature: 'signed-value',
    timestamp: '123',
  },
  expiresAt: '2026-11-14T12:00:00Z',
}

describe('signed provider upload boundary', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('accepts only HTTPS Cloudinary image upload instructions without query or credentials', () => {
    expect(validateUploadInstruction(instruction).hostname).toBe(
      'api.cloudinary.com',
    )
    expect(() =>
      validateUploadInstruction({
        ...instruction,
        uploadUrl:
          'https://user:pass@api.cloudinary.com/v1_1/test/image/upload',
      }),
    ).toThrow()
    expect(() =>
      validateUploadInstruction({
        ...instruction,
        uploadUrl:
          'https://api.cloudinary.com/v1_1/test/image/upload?next=https://evil.test',
      }),
    ).toThrow()
    expect(() =>
      validateUploadInstruction({
        ...instruction,
        uploadUrl: 'http://api.cloudinary.com/v1_1/test/image/upload',
      }),
    ).toThrow()
  })

  it('sends only the signed multipart fields and bytes without browser credentials or referrer', async () => {
    const fetch = vi.fn().mockResolvedValue({ ok: true })
    vi.stubGlobal('fetch', fetch)
    const file = new File(['image'], 'category.png', { type: 'image/png' })
    await uploadImageBytes(instruction, file, new AbortController().signal)

    expect(fetch).toHaveBeenCalledOnce()
    const [url, init] = fetch.mock.calls[0] as [URL, RequestInit]
    expect(url.hostname).toBe('api.cloudinary.com')
    expect(init.credentials).toBe('omit')
    expect(init.referrerPolicy).toBe('no-referrer')
    expect(init.headers).toBeUndefined()
    expect(init.body).toBeInstanceOf(FormData)
  })
})

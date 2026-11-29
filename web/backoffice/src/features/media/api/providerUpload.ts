import type { UploadIntentInstruction } from './media'

const cloudinaryUploadPath = /^\/v1_1\/[A-Za-z0-9_-]+\/image\/upload$/

export function validateUploadInstruction(
  instruction: UploadIntentInstruction,
): URL {
  const destination = new URL(instruction.uploadUrl)
  if (
    destination.protocol !== 'https:' ||
    destination.hostname !== 'api.cloudinary.com' ||
    destination.port !== '' ||
    destination.username !== '' ||
    destination.password !== '' ||
    destination.search !== '' ||
    destination.hash !== '' ||
    !cloudinaryUploadPath.test(destination.pathname) ||
    typeof instruction.fields !== 'object' ||
    instruction.fields === null ||
    Object.values(instruction.fields).some((value) => typeof value !== 'string')
  ) {
    throw new Error('The upload service returned an invalid destination.')
  }

  return destination
}

export async function uploadImageBytes(
  instruction: UploadIntentInstruction,
  file: File,
  signal: AbortSignal,
): Promise<void> {
  const destination = validateUploadInstruction(instruction)
  const body = new FormData()
  for (const [key, value] of Object.entries(instruction.fields))
    body.append(key, value)
  body.append('file', file, file.name)

  const response = await fetch(destination, {
    method: 'POST',
    body,
    credentials: 'omit',
    redirect: 'error',
    referrerPolicy: 'no-referrer',
    signal,
  })
  if (!response.ok) throw new Error('The image upload was not accepted.')
}

import { ProductGallery } from './ProductGallery'
import i18n from '@/app/i18n'
import type {
  ProductGalleryRequest,
  ProductGalleryView,
} from '@/shared/api/generated/model'
import { server } from '@/test/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  cleanup,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const context = vi.hoisted(() => ({
  subject: 'owner',
  read: true,
  write: true,
  media: true,
}))
const transfers = vi.hoisted(() => ({
  active: 0,
  maximum: 0,
  starts: [] as string[],
  pending: new Map<string, { ready: () => void; fail: () => void }>(),
}))
vi.mock('@/features/auth/session', () => ({
  useSession: () => ({ subject: context.subject }),
}))
vi.mock('@/features/shops/components/useWorkspaceCapabilities', () => ({
  useWorkspaceCapabilities: () => ({
    data: {
      productRead: context.read,
      productWrite: context.write,
      shopMediaRead: context.media,
      shopMediaUpload: context.media,
    },
  }),
}))
vi.mock('@tanstack/react-router', () => ({ useBlocker: vi.fn() }))
vi.mock('@/features/media', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/features/media')>()
  const { useState } = await import('react')

  return {
    ...actual,
    useDirectUpload: (
      _scope: unknown,
      onReady: (ready: {
        mediaId: string
        image: {
          id: string
          url: string
          thumbnailUrl: string
          previewUrl: string
        }
      }) => void,
    ) => {
      const [pending, setPending] = useState(false)
      const [error, setError] = useState<string>()

      return {
        pending,
        error,
        phase: 'uploading',
        recoveryAvailable: false,
        cancel: () => {
          setPending(false)
        },
        resume: vi.fn(),
        start: (file: File) =>
          new Promise<void>((resolve) => {
            setPending(true)
            setError(undefined)
            transfers.starts.push(file.name)
            transfers.active++
            transfers.maximum = Math.max(transfers.maximum, transfers.active)
            const finish = () => {
              transfers.active--
              setPending(false)
              resolve()
            }
            transfers.pending.set(file.name, {
              ready: () => {
                const id = `media-${file.name}`
                onReady({
                  mediaId: id,
                  image: {
                    id,
                    url: 'https://image',
                    thumbnailUrl: 'https://thumb',
                    previewUrl: 'https://preview',
                  },
                })
                finish()
              },
              fail: () => {
                setError('uploadFailed')
                finish()
              },
            })
          }),
      }
    },
  }
})

const original = (): ProductGalleryView => ({
  productId: 'product',
  version: 4,
  clearedSkuImageCount: 0,
  entries: ['one', 'two'].map((id, position) => ({
    id,
    mediaId: `media-${id}`,
    position,
    image: {
      id: `media-${id}`,
      url: 'https://image',
      thumbnailUrl: 'https://thumb',
      previewUrl: 'https://preview',
    },
    skuReferenceCount: position === 0 ? 2 : 0,
  })),
})
let current: ProductGalleryView
let writes: ProductGalleryRequest[]
let reads: number
let client: QueryClient

function mount(shopId = 'shop') {
  return render(
    <QueryClientProvider client={client}>
      <ProductGallery shopId={shopId} productId="product" />
    </QueryClientProvider>,
  )
}

const confirmAction = vi.fn(() => true)
beforeEach(async () => {
  await i18n.changeLanguage('en')
  context.subject = 'owner'
  context.read = true
  context.write = true
  context.media = true
  transfers.active = 0
  transfers.maximum = 0
  transfers.starts = []
  transfers.pending.clear()
  current = original()
  writes = []
  reads = 0
  client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  vi.spyOn(window, 'confirm').mockImplementation(
    confirmAction.mockReset().mockReturnValue(true),
  )
  server.use(
    http.get('*/bff/csrf', () =>
      HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'token' }),
    ),
    http.get(
      '*/api/ecommerce/shops/:shopId/products/:productId/gallery',
      () => {
        reads++

        return HttpResponse.json(current)
      },
    ),
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/gallery',
      async ({ request }) => {
        const body = (await request.json()) as ProductGalleryRequest
        writes.push(body)
        current = {
          ...current,
          version: current.version + 1,
          entries: body.entries.map((entry, position) => ({
            id: entry.id ?? `saved-${entry.mediaId}`,
            mediaId: entry.mediaId,
            position,
            image: {
              id: entry.mediaId,
              url: 'https://image',
              thumbnailUrl: 'https://thumb',
              previewUrl: 'https://preview',
            },
            skuReferenceCount: 0,
          })),
          clearedSkuImageCount: body.clearSkuImageEntryIds.length ? 2 : 0,
        }

        return HttpResponse.json(current)
      },
    ),
  )
})

afterEach(() => {
  cleanup()
  client.clear()
  server.resetHandlers()
  vi.restoreAllMocks()
})

it('reorders retained images without Media access and keeps the original Product token across refetch', async () => {
  context.media = false
  const user = userEvent.setup()
  mount()
  await screen.findByRole('button', { name: 'Move image 2 earlier' })
  await user.click(screen.getByRole('button', { name: 'Move image 2 earlier' }))
  current = { ...current, version: 9 }
  await act(() => client.invalidateQueries({ queryKey: ['products'] }))
  await user.click(screen.getByRole('button', { name: 'Save gallery' }))
  await waitFor(() => expect(writes).toHaveLength(1))
  expect(writes[0]).toEqual({
    expectedVersion: 4,
    entries: [
      { id: 'two', mediaId: 'media-two' },
      { id: 'one', mediaId: 'media-one' },
    ],
    clearSkuImageEntryIds: [],
  })
  expect(screen.getByRole('button', { name: 'Upload images' })).toBeDisabled()
})

it('requires explicit clear confirmation for referenced removal and preserves cancelled drafts', async () => {
  const user = userEvent.setup()
  mount()
  await screen.findByRole('button', { name: 'Remove image 1' })
  confirmAction.mockReturnValueOnce(false)
  await user.click(screen.getByRole('button', { name: 'Remove image 1' }))
  expect(screen.getAllByRole('listitem')).toHaveLength(2)
  await user.click(screen.getByRole('button', { name: 'Remove image 1' }))
  expect(confirmAction).toHaveBeenCalledWith(
    expect.stringContaining('all 2 SKU'),
  )
  confirmAction.mockReturnValueOnce(false)
  await user.click(
    screen.getByRole('button', { name: 'Discard gallery changes' }),
  )
  expect(screen.getAllByRole('listitem')).toHaveLength(1)
  await user.click(screen.getByRole('button', { name: 'Save gallery' }))
  await waitFor(() => expect(writes[0]?.clearSkuImageEntryIds).toEqual(['one']))
})

it('keeps file selection order with two active uploads and preserves ready neighbors after failure', async () => {
  const user = userEvent.setup()
  current = { ...current, entries: [] }
  mount()
  await screen.findByRole('button', { name: 'Upload images' })
  await user.click(screen.getByRole('button', { name: 'Upload images' }))
  await user.upload(
    screen.getByLabelText('Choose gallery images'),
    ['a', 'b', 'c'].map(
      (name) => new File(['bytes'], `${name}.png`, { type: 'image/png' }),
    ),
  )
  await waitFor(() => expect(transfers.starts).toEqual(['a.png', 'b.png']))
  act(() => {
    transfers.pending.get('b.png')!.ready()
  })
  await waitFor(() =>
    expect(transfers.starts).toEqual(['a.png', 'b.png', 'c.png']),
  )
  act(() => {
    transfers.pending.get('a.png')!.fail()
    transfers.pending.get('c.png')!.ready()
  })
  expect(transfers.maximum).toBe(2)
  expect(screen.getByRole('button', { name: 'Save gallery' })).toBeDisabled()
  expect(screen.getAllByText('Ready to save')).toHaveLength(2)
  await user.click(
    await screen.findByRole('button', { name: 'Discard upload' }),
  )
  await user.click(screen.getByRole('button', { name: 'Save gallery' }))
  await waitFor(() => expect(writes).toHaveLength(1))
  expect(writes[0]?.entries.map((entry) => entry.mediaId)).toEqual([
    'media-b.png',
    'media-c.png',
  ])
})

it('recognizes an uncertain committed save using server IDs and prevents duplicate creation retries', async () => {
  const user = userEvent.setup()
  current = { ...current, entries: [] }
  server.use(
    http.put(
      '*/api/ecommerce/shops/:shopId/products/:productId/gallery',
      async ({ request }) => {
        const body = (await request.json()) as ProductGalleryRequest
        writes.push(body)
        current = {
          ...current,
          version: 5,
          entries: [
            {
              id: 'server-id',
              mediaId: body.entries[0]!.mediaId,
              position: 0,
              image: {
                id: body.entries[0]!.mediaId,
                url: 'https://image',
                thumbnailUrl: 'https://thumb',
                previewUrl: 'https://preview',
              },
              skuReferenceCount: 0,
            },
          ],
        }

        return HttpResponse.error()
      },
    ),
  )
  mount()
  await screen.findByRole('button', { name: 'Upload images' })
  await user.click(screen.getByRole('button', { name: 'Upload images' }))
  await user.upload(
    screen.getByLabelText('Choose gallery images'),
    new File(['bytes'], 'new.png', { type: 'image/png' }),
  )
  await waitFor(() => expect(transfers.starts).toEqual(['new.png']))
  act(() => {
    transfers.pending.get('new.png')!.ready()
  })
  await user.click(screen.getByRole('button', { name: 'Save gallery' }))
  await screen.findByText(/current gallery matches this save/)
  expect(
    screen.getByRole('button', { name: 'Retry reviewed gallery' }),
  ).toBeDisabled()
  await user.click(screen.getByRole('button', { name: 'Use current gallery' }))
  await waitFor(() =>
    expect(
      screen.queryByRole('region', { name: 'Review gallery save' }),
    ).not.toBeInTheDocument(),
  )
  expect(writes).toHaveLength(1)
})

it('bounds selection at ten, confirms replacement impact, and renders a read-only capability variant', async () => {
  const user = userEvent.setup()
  const mounted = mount()
  await screen.findByRole('button', { name: 'Replace image 1' })
  confirmAction.mockReturnValueOnce(false)
  await user.click(screen.getByRole('button', { name: 'Replace image 1' }))
  expect(confirmAction).toHaveBeenCalledWith(expect.stringContaining('2 SKUs'))
  await user.click(screen.getByRole('button', { name: 'Upload images' }))
  await user.upload(
    screen.getByLabelText('Choose gallery images'),
    Array.from(
      { length: 9 },
      (_, index) => new File(['bytes'], `${index}.png`, { type: 'image/png' }),
    ),
  )
  expect(screen.getByText(/gallery accepts up to ten/)).toBeInTheDocument()
  expect(transfers.starts).toHaveLength(0)
  context.write = false
  mounted.rerender(
    <QueryClientProvider client={client}>
      <ProductGallery shopId="shop" productId="product" />
    </QueryClientProvider>,
  )
  expect(
    screen.queryByRole('button', { name: 'Save gallery' }),
  ).not.toBeInTheDocument()
  expect(
    within(screen.getByRole('list')).getAllByRole('listitem'),
  ).toHaveLength(2)
})

it('does not GET without Product read and fences late upload completion after same-owner Shop changes', async () => {
  const user = userEvent.setup()
  const mounted = mount()
  await screen.findByRole('button', { name: 'Upload images' })
  await user.click(screen.getByRole('button', { name: 'Upload images' }))
  await user.upload(
    screen.getByLabelText('Choose gallery images'),
    new File(['bytes'], 'late.png', { type: 'image/png' }),
  )
  await waitFor(() => expect(transfers.starts).toEqual(['late.png']))
  mounted.rerender(
    <QueryClientProvider client={client}>
      <ProductGallery shopId="other-shop" productId="product" />
    </QueryClientProvider>,
  )
  await screen.findByRole('button', { name: 'Upload images' })
  act(() => {
    transfers.pending.get('late.png')!.ready()
  })
  expect(screen.getByRole('button', { name: 'Save gallery' })).toBeDisabled()
  expect(screen.queryByText('late.png')).not.toBeInTheDocument()
  const before = reads
  context.read = false
  mounted.rerender(
    <QueryClientProvider client={client}>
      <ProductGallery shopId="no-read-shop" productId="product" />
    </QueryClientProvider>,
  )
  expect(
    screen.getByText(/Product read access is required/),
  ).toBeInTheDocument()
  expect(reads).toBe(before)
})

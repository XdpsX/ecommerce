import { publicationApi } from '../api/publication'
import { ProductPublicationActions } from './ProductPublicationActions'
import i18n from '@/app/i18n'
import { ApiError } from '@/shared/api/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'

vi.mock('@/features/auth/session', () => ({
  useSession: () => ({ subject: 'owner' }),
}))
vi.mock('@/features/shops/components/useWorkspaceCapabilities', () => ({
  useWorkspaceCapabilities: () => ({
    data: { productRead: true, productWrite: true },
  }),
}))
vi.mock('@tanstack/react-router', () => ({ useBlocker: vi.fn() }))
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
})

it('confirms archive and retries only against the reviewed Product version', async () => {
  await i18n.changeLanguage('en')
  const user = userEvent.setup()
  const initial = {
    productId: 'p',
    version: 2,
    publicationStatus: 'PUBLISHED' as const,
    effectivelyVisible: false,
    publicationBlockers: [],
  }
  const update = vi
    .spyOn(publicationApi, 'update')
    .mockRejectedValueOnce(new Error('unknown'))
    .mockResolvedValue({
      ...initial,
      version: 5,
      publicationStatus: 'ARCHIVED',
    })
  vi.spyOn(publicationApi, 'get').mockResolvedValue({ ...initial, version: 4 })
  vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValue(true)
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ProductPublicationActions shopId="s" productId="p" initial={initial} />
    </QueryClientProvider>,
  )
  expect(screen.getByText('Not publicly visible')).toBeInTheDocument()
  await user.click(screen.getByText('Archive'))
  expect(update).not.toHaveBeenCalled()
  await user.click(screen.getByText('Archive'))
  await user.click(await screen.findByText('Check current state'))
  expect(update).toHaveBeenCalledTimes(1)
  await user.click(await screen.findByText('Retry reviewed changes'))
  expect(update).toHaveBeenLastCalledWith('s', 'p', {
    expectedVersion: 4,
    publicationStatus: 'ARCHIVED',
  })
  expect(await screen.findByText('Restore to draft')).toBeInTheDocument()
})

it('explains a rejected publish without offering an uncertain retry', async () => {
  await i18n.changeLanguage('en')
  const user = userEvent.setup()
  vi.spyOn(publicationApi, 'update').mockRejectedValue(
    new ApiError(409, 'PRODUCT_PUBLICATION_BLOCKED', 'Blocked'),
  )
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ProductPublicationActions
        shopId="s"
        productId="p"
        initial={{
          productId: 'p',
          version: 2,
          publicationStatus: 'DRAFT',
          effectivelyVisible: false,
          publicationBlockers: [],
        }}
      />
    </QueryClientProvider>,
  )
  await user.click(screen.getByRole('button', { name: 'Publish' }))
  expect(
    await screen.findByText(/Add an active, compatible SKU/),
  ).toBeInTheDocument()
  expect(screen.queryByText('Check current state')).not.toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Archive' })).toBeEnabled()
})

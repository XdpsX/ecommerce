import { expect, type Page, test } from '@playwright/test'

const brandId = '22222222-2222-4222-8222-222222222222'
const brand = {
  id: brandId,
  name: 'Acme',
  slug: 'acme',
  description: null,
  logoAssetId: null,
  status: 'INACTIVE',
  visibility: 'PRIVATE',
  effectivelyVisible: false,
  version: 0,
  createdAt: '2026-01-01T00:00:00Z',
  createdBy: '11111111-1111-4111-8111-111111111111',
  updatedAt: '2026-01-01T00:00:00Z',
  updatedBy: '11111111-1111-4111-8111-111111111111',
}

async function mockBrandApi(page: Page) {
  await page.route('**/bff/session', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        subject: '11111111-1111-4111-8111-111111111111',
        displayName: 'Demo Admin',
      }),
    }),
  )
  await page.route('**/api/ecommerce/admin/brands?*', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        content: [brand],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    }),
  )
  await page.route(`**/api/ecommerce/admin/brands/${brandId}`, (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify(brand),
    }),
  )
}

test('Brand status and visibility options stay interactive in the native edit dialog', async ({
  page,
}) => {
  await mockBrandApi(page)
  await page.goto('/brands')
  await expect(
    page.getByRole('heading', { name: 'Brands', level: 1 }),
  ).toBeVisible()
  await page
    .getByRole('row', { name: /Acme/ })
    .getByRole('button', { name: 'Edit' })
    .click()

  const dialog = page.getByRole('dialog', { name: 'Edit brand' })
  await expect(dialog).toBeVisible()

  const status = dialog.getByRole('combobox', { name: 'Status' })
  await status.click()
  const active = dialog.getByRole('option', { name: 'Active', exact: true })
  await expect(active).toBeVisible()
  await expect(dialog.locator('[role="listbox"]')).toBeVisible()
  await active.click()
  await expect(status).toContainText('Active')

  const visibility = dialog.getByRole('combobox', { name: 'Visibility' })
  await visibility.click()
  const publicOption = dialog.getByRole('option', {
    name: 'Public',
    exact: true,
  })
  await expect(publicOption).toBeVisible()
  await publicOption.click()
  await expect(visibility).toContainText('Public')
})

import { expect, type Page, test } from '@playwright/test'

const subject = '11111111-1111-4111-8111-111111111111'
const rootId = '22222222-2222-4222-8222-222222222222'
const childId = '33333333-3333-4333-8333-333333333333'
const createdAt = '2026-01-01T00:00:00Z'
const updatedAt = '2026-02-01T00:00:00Z'

function category(id: string, name: string, parentId: string | null = null) {
  return {
    id,
    parentId,
    name,
    slug: name.toLowerCase().replaceAll(' ', '-'),
    description: null,
    imageAssetId: null,
    status: 'ACTIVE',
    visibility: 'PUBLIC',
    displayOrder: 0,
    version: 1,
    structureRevision: 1,
    createdAt,
    createdBy: subject,
    updatedAt,
    updatedBy: subject,
    effectivelyVisible: parentId === null,
  }
}

async function mockBackoffice(page: Page) {
  const listRequests: string[] = []
  await page.route('**/bff/session', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ subject, displayName: 'Demo Admin' }),
    }),
  )
  await page.route('**/bff/csrf', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ token: 'csrf-test', headerName: 'X-CSRF-TOKEN' }),
    }),
  )
  await page.route('**/api/ecommerce/admin/categories/structure', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        structureRevision: 1,
        maxDepth: 8,
        categories: [
          {
            category: category(rootId, 'Electronics'),
            depth: 1,
            effectivelyVisible: true,
          },
          {
            category: category(childId, 'Audio', rootId),
            depth: 2,
            effectivelyVisible: true,
          },
        ],
      }),
    }),
  )
  await page.route('**/api/ecommerce/admin/categories?*', (route) => {
    listRequests.push(route.request().url())
    const isParentSearch =
      new URL(route.request().url()).searchParams.get('q') === 'Electronics'
    const content = isParentSearch
      ? [category(rootId, 'Electronics'), category(childId, 'Audio', rootId)]
      : [category(rootId, 'Electronics')]

    return route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({
        content,
        totalElements: content.length,
        totalPages: 1,
        number: 0,
        size: 20,
      }),
    })
  })

  return listRequests
}

test('category filters apply on submit and supported headers drive server sort', async ({
  page,
}) => {
  const listRequests = await mockBackoffice(page)
  await page.goto('/categories')
  await expect(
    page.getByRole('heading', { name: 'Categories', level: 1 }),
  ).toBeVisible()
  await page.getByRole('button', { name: 'Show filters' }).click()
  const search = page.getByRole('textbox', { name: 'Search name or slug' })
  await expect(search).toHaveAttribute(
    'placeholder',
    'Search categories by name or slug',
  )
  await expect(search.locator('xpath=preceding-sibling::svg')).toBeVisible()
  const searchPaddingLeft = await search.evaluate((input) =>
    Number.parseFloat(getComputedStyle(input).paddingLeft),
  )
  expect(searchPaddingLeft).toBeGreaterThan(28)
  await search.fill('audio')
  await page.getByRole('combobox', { name: 'Status', exact: true }).click()
  await page.getByRole('option', { name: 'Active', exact: true }).click()
  await expect.poll(() => listRequests.length).toBe(1)
  await search.press('Enter')
  await expect(page).toHaveURL(/q=audio/)
  await expect.poll(() => listRequests.length).toBe(2)
  expect(new URL(listRequests.at(-1)!).searchParams.get('status')).toBe(
    'ACTIVE',
  )

  await search.fill('unsubmitted')
  await page.getByRole('button', { name: 'Name' }).click()
  await expect(search).toHaveValue('unsubmitted')
  await expect(page).toHaveURL(/sortBy=name/)
  await expect(page).toHaveURL(/sortDirection=asc/)
  await expect(
    page.getByRole('columnheader', { name: /Name/ }),
  ).toHaveAttribute('aria-sort', 'ascending')
  await expect(
    page.getByRole('columnheader', { name: /Updated/ }),
  ).not.toHaveAttribute('aria-sort', /ascending|descending/)
  await page.goBack()
  await expect(page).toHaveURL(/q=audio/)
  await expect(search).toHaveValue('audio')
  await page.goForward()
  await expect(page).toHaveURL(/sortBy=name/)
  await expect(search).toHaveValue('audio')
  await expect.poll(() => listRequests.length).toBe(5)
})

test('Parent picker stays anchored in the dialog and collapsed navigation keeps child links reachable', async ({
  page,
}) => {
  await mockBackoffice(page)
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.goto('/categories')
  await expect(
    page.getByRole('heading', { name: 'Categories', level: 1 }),
  ).toBeVisible()
  await page.getByRole('button', { name: 'Collapse sidebar' }).click()
  const expand = page.getByRole('button', { name: 'Expand sidebar' })
  await expect(expand).toHaveAttribute('aria-expanded', 'false')
  await page.getByRole('button', { name: 'Categories' }).click()
  await expect(page.getByRole('link', { name: 'List' })).toBeVisible()
  await expect(
    page.getByRole('link', { name: 'Category structure' }),
  ).toBeVisible()
  await page.reload()
  const persistedExpand = page.getByRole('button', { name: 'Expand sidebar' })
  await expect(persistedExpand).toBeVisible()
  await persistedExpand.click()
  await expect(
    page.getByRole('button', { name: 'Collapse sidebar' }),
  ).toHaveAttribute('aria-expanded', 'true')

  await page.getByRole('button', { name: 'New category' }).click()
  const dialog = page.getByRole('dialog', { name: 'Create category' })
  const status = dialog.getByLabel('Status', { exact: true })
  const statusHelp = dialog.getByRole('button', {
    name: 'Show help for Status',
  })
  const statusTooltip = page.getByRole('tooltip')
  await statusHelp.hover()
  await expect(statusTooltip).toBeVisible()
  await expect(statusTooltip).toContainText(
    'Status controls whether the category is active.',
  )
  const tooltipBounds = await statusTooltip.boundingBox()
  const dialogBounds = await dialog.boundingBox()
  expect(tooltipBounds?.x).toBeGreaterThanOrEqual(dialogBounds?.x ?? 0)
  expect(
    (tooltipBounds?.x ?? 0) + (tooltipBounds?.width ?? 0),
  ).toBeLessThanOrEqual((dialogBounds?.x ?? 0) + (dialogBounds?.width ?? 0))
  await page.mouse.move(
    tooltipBounds!.x + tooltipBounds!.width / 2,
    tooltipBounds!.y + tooltipBounds!.height / 2,
  )
  await expect(statusTooltip).toBeVisible()
  await page.mouse.move(0, 0)
  await expect(statusTooltip).toBeHidden()
  await statusHelp.focus()
  await expect(statusTooltip).toBeVisible()
  const focusedTooltipBounds = await statusTooltip.boundingBox()
  expect(focusedTooltipBounds?.x).toBeGreaterThanOrEqual(0)
  expect(
    (focusedTooltipBounds?.x ?? 0) + (focusedTooltipBounds?.width ?? 0),
  ).toBeLessThanOrEqual(1280)
  await page.keyboard.press('Escape')
  await expect(statusTooltip).toBeHidden()
  await expect(dialog).toBeVisible()
  await expect(status).toHaveValue('INACTIVE')
  const visibilityHelp = dialog.getByRole('button', {
    name: 'Show help for Visibility',
  })
  await visibilityHelp.focus()
  const visibilityTooltip = page.getByRole('tooltip')
  await expect(visibilityTooltip).toContainText(
    'Effective visibility also requires this category and every ancestor',
  )
  await expect(visibilityTooltip).toHaveCSS(
    'background-color',
    'rgb(255, 255, 255)',
  )
  const visibilityBounds = await visibilityTooltip.boundingBox()
  expect(visibilityBounds?.x).toBeGreaterThanOrEqual(dialogBounds?.x ?? 0)
  expect(
    (visibilityBounds?.x ?? 0) + (visibilityBounds?.width ?? 0),
  ).toBeLessThanOrEqual((dialogBounds?.x ?? 0) + (dialogBounds?.width ?? 0))
  await page.keyboard.press('Escape')
  await expect(visibilityTooltip).toBeHidden()
  const trigger = dialog.getByRole('combobox', { name: 'Parent category' })
  const header = dialog.locator('.category-drawer-header')
  const footer = dialog.locator('.category-form-footer')
  const formBody = dialog.locator('.category-form-body')
  const pageScrollBefore = await page.evaluate(() => window.scrollY)
  const before = {
    dialog: await dialog.boundingBox(),
    header: await header.boundingBox(),
    footer: await footer.boundingBox(),
  }
  await trigger.click()
  const listbox = page.getByRole('listbox')
  await expect(listbox).toBeVisible()
  const parentSearch = page.getByRole('combobox', {
    name: 'Search parent categories',
  })
  await expect(parentSearch).toBeVisible()
  await expect(parentSearch).toHaveAttribute(
    'placeholder',
    'Search by category name or path',
  )
  await expect(
    parentSearch.locator('xpath=preceding-sibling::svg'),
  ).toBeVisible()
  await expect(
    listbox.locator('[role="option"][data-selected] > svg'),
  ).toBeVisible()
  const after = {
    dialog: await dialog.boundingBox(),
    header: await header.boundingBox(),
    footer: await footer.boundingBox(),
  }
  expect(after.dialog?.x).toBe(before.dialog?.x)
  expect(after.dialog?.width).toBe(before.dialog?.width)
  expect(after.header?.y).toBe(before.header?.y)
  expect(after.footer?.y).toBe(before.footer?.y)
  expect(await page.evaluate(() => window.scrollY)).toBe(pageScrollBefore)
  await expect(formBody).toHaveCSS('overflow-y', 'auto')

  await parentSearch.fill('Electronics')
  await expect(listbox.getByRole('option')).toHaveCount(2)
  await listbox
    .getByRole('option', { name: 'Electronics', exact: true })
    .click()
  await expect(trigger).toContainText('Electronics')
})

test('authenticated shell keeps its collapsed grid across tablet and mobile breakpoints', async ({
  page,
}) => {
  await mockBackoffice(page)
  await page.addInitScript(() => {
    localStorage.setItem('backoffice.sidebar.collapsed', 'true')
  })
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.goto('/categories')
  const shell = page.locator('.app-shell')
  const sidebar = page.locator('.app-sidebar')
  const workspace = page.locator('.app-workspace')

  for (const viewport of [
    { width: 390, height: 844 },
    { width: 767, height: 1024 },
    { width: 768, height: 1024 },
    { width: 769, height: 1024 },
    { width: 820, height: 1180 },
    { width: 1024, height: 768 },
    { width: 1280, height: 900 },
  ]) {
    await page.setViewportSize(viewport)
    if (viewport.width <= 767) {
      await expect(shell).toHaveCSS('display', 'flex')
      await expect(sidebar).toBeHidden()
      await expect(
        page.getByRole('button', { name: 'Open navigation' }),
      ).toBeVisible()
      continue
    }

    await expect(shell).toHaveClass(/is-authenticated is-sidebar-collapsed/)
    await expect(shell).toHaveCSS('display', 'grid')
    await expect(sidebar).toBeVisible()
    const sidebarBounds = await sidebar.boundingBox()
    const workspaceBounds = await workspace.boundingBox()
    expect(sidebarBounds?.width).toBeCloseTo(76, 0)
    expect(workspaceBounds?.x).toBeCloseTo(sidebarBounds?.width ?? 0, 0)
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth),
    ).toBeLessThanOrEqual(viewport.width)
  }
})

test('Parent picker supports touch on a narrow mobile viewport', async ({
  browser,
}) => {
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
  })
  const page = await context.newPage()
  await mockBackoffice(page)
  await page.goto('/categories')
  await page.getByRole('button', { name: 'New category' }).click()
  const dialog = page.getByRole('dialog', { name: 'Create category' })
  const statusHelp = dialog.getByRole('button', {
    name: 'Show help for Status',
  })
  const helpBounds = await statusHelp.boundingBox()
  expect(helpBounds).not.toBeNull()
  await page.touchscreen.tap(
    helpBounds!.x + helpBounds!.width / 2,
    helpBounds!.y + helpBounds!.height / 2,
  )
  const statusTooltip = page.getByRole('tooltip')
  await expect(statusTooltip).toBeVisible()
  await page.touchscreen.tap(
    helpBounds!.x + helpBounds!.width / 2,
    helpBounds!.y + helpBounds!.height / 2,
  )
  await expect(statusTooltip).toBeHidden()
  const trigger = dialog.getByRole('combobox', { name: 'Parent category' })
  const bounds = await trigger.boundingBox()
  expect(bounds).not.toBeNull()
  const x = bounds!.x + bounds!.width / 2
  const y = bounds!.y + bounds!.height / 2
  await page.touchscreen.tap(x, y)
  const listbox = page.getByRole('listbox')
  await expect(listbox).toBeVisible()
  await page.touchscreen.tap(x, y)
  await expect(listbox).toBeHidden()
  await page.touchscreen.tap(x, y)
  await expect(listbox).toBeVisible()
  await context.close()
})

test('session recovery keeps the open Category draft mounted and blocks edits', async ({
  page,
}) => {
  await mockBackoffice(page)
  let failNextSessionCheck = false
  await page.route('**/bff/session', (route) => {
    if (failNextSessionCheck) {
      failNextSessionCheck = false

      return route.fulfill({
        status: 503,
        contentType: 'application/problem+json',
        body: JSON.stringify({ status: 503 }),
      })
    }

    return route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ subject, displayName: 'Demo Admin' }),
    })
  })
  await page.goto('/categories')
  await page.getByRole('button', { name: 'New category' }).click()

  const dialog = page.getByRole('dialog', { name: 'Create category' })
  const name = dialog.getByRole('textbox', { name: 'Name', exact: true })
  await name.fill('Unsaved demo')
  const nameNode = await name.elementHandle()
  failNextSessionCheck = true
  const sessionCheck = page.waitForRequest((request) => {
    const url = new URL(request.url())

    return request.method() === 'GET' && url.pathname.endsWith('/bff/session')
  })
  await page.evaluate(() => {
    window.dispatchEvent(new Event('visibilitychange'))
  })
  await sessionCheck

  await expect(
    dialog.getByText('Your session could not be checked.'),
  ).toBeVisible()
  await expect(name).toHaveValue('Unsaved demo')
  expect(await nameNode?.evaluate((element) => element.isConnected)).toBe(true)
  const save = dialog.locator('.category-form-footer button[type="submit"]')
  await expect(save).toBeVisible()
  expect(
    await save.evaluate((button) => button.closest('[inert]')),
  ).not.toBeNull()

  await name.focus()
  await expect(name).not.toBeFocused()
  failNextSessionCheck = false
  await dialog.getByRole('button', { name: 'Try again' }).click()
  await expect(
    dialog.getByText('Your session could not be checked.'),
  ).toBeHidden()
  await expect(name).toHaveValue('Unsaved demo')
  expect(await nameNode?.evaluate((element) => element.isConnected)).toBe(true)
  await expect(save).toBeEnabled()
})

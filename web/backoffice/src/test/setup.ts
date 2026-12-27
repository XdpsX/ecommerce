import '@testing-library/jest-dom/vitest'
import { server } from './server'
import { http, HttpResponse } from 'msw'
import { afterAll, afterEach, beforeAll } from 'vitest'

// jsdom lacks pointer capture used by draggable toasts and popup controls.
if (!HTMLElement.prototype.setPointerCapture) {
  HTMLElement.prototype.setPointerCapture = () => undefined
  HTMLElement.prototype.releasePointerCapture = () => undefined
  HTMLElement.prototype.hasPointerCapture = () => false
}

if (!window.matchMedia) {
  window.matchMedia = (media) => {
    const queryList = {
      matches: false,
      media,
      onchange: null,
      addEventListener: () => undefined,
      removeEventListener: () => undefined,
      dispatchEvent: () => false,
    }
    Object.assign(queryList, {
      ['addListener']: () => undefined,
      ['removeListener']: () => undefined,
    })

    return queryList as unknown as MediaQueryList
  }
}

function installDefaultHandlers() {
  server.use(
    http.get('*/api/ecommerce/workspaces', () =>
      HttpResponse.json({
        platform: true,
        categoryRead: true,
        categoryWrite: true,
        brandRead: true,
        brandWrite: true,
        variantOptionRead: true,
        variantOptionWrite: true,
        shopRegistryRead: true,
        shopProvision: false,
        shopRead: false,
        shopWrite: false,
        inventoryRead: false,
        inventoryWrite: false,
        orderRead: false,
        orderWrite: false,
        afterSalesRead: false,
        afterSalesWrite: false,
      }),
    ),
    http.get('*/api/ecommerce/shops', () =>
      HttpResponse.json({
        content: [],
        totalElements: 0,
        totalPages: 0,
        number: 0,
        size: 20,
      }),
    ),
  )
}

beforeAll(() => {
  installDefaultHandlers()
  server.listen({ onUnhandledFrame: 'error' })
})
afterEach(() => {
  server.resetHandlers()
  installDefaultHandlers()
})
afterAll(() => server.close())

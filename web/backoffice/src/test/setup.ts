import '@testing-library/jest-dom/vitest'
import { server } from './server'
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

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

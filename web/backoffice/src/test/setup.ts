import '@testing-library/jest-dom/vitest'
import { server } from './server'
import { afterAll, afterEach, beforeAll } from 'vitest'

// jsdom lacks pointer capture used by draggable toasts and popup controls.
if (!HTMLElement.prototype.setPointerCapture) {
  HTMLElement.prototype.setPointerCapture = () => undefined
  HTMLElement.prototype.releasePointerCapture = () => undefined
  HTMLElement.prototype.hasPointerCapture = () => false
}

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

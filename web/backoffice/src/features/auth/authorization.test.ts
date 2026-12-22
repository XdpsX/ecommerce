import {
  authorizationUrl,
  beginAuthorization,
  clearPendingAuthorizationAttempt,
  hasPendingAuthorizationAttempt,
} from './authorization'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

describe('OIDC authorization entry', () => {
  beforeEach(() => {
    sessionStorage.clear()
    vi.resetModules()
  })

  afterEach(() => {
    clearPendingAuthorizationAttempt()
    vi.restoreAllMocks()
  })

  it('builds a same-origin authorization URL with safe return, locale and theme hints', () => {
    const url = new URL(
      authorizationUrl('/brands?page=2#list', 'vi', 'dark'),
      window.location.origin,
    )

    expect(url.pathname).toBe('/oauth2/authorization/identity')
    expect(url.searchParams.get('returnTo')).toBe('/brands?page=2#list')
    expect(url.searchParams.get('ui_locales')).toBe('vi')
    expect(url.searchParams.get('ui_theme')).toBe('dark')
  })

  it('marks one automatic attempt before navigation and leaves a retry explicit', async () => {
    const navigate = vi.fn()
    expect(
      beginAuthorization('/oauth2/authorization/identity', false, navigate),
    ).toBe(true)
    expect(hasPendingAuthorizationAttempt()).toBe(true)
    expect(navigate).toHaveBeenCalledExactlyOnceWith(
      '/oauth2/authorization/identity',
    )

    const freshModule = await import('./authorization')
    expect(freshModule.hasPendingAuthorizationAttempt()).toBe(true)
    expect(freshModule.beginAuthorization('/retry', false, navigate)).toBe(
      false,
    )
    expect(freshModule.beginAuthorization('/retry', true, navigate)).toBe(true)
    expect(navigate).toHaveBeenNthCalledWith(2, '/retry')
  })

  it('falls back to the explicit retry when session storage is blocked', () => {
    const original = Object.getOwnPropertyDescriptor(window, 'sessionStorage')
    const navigate = vi.fn()
    Object.defineProperty(window, 'sessionStorage', {
      configurable: true,
      get: () => {
        throw new DOMException('Storage blocked', 'SecurityError')
      },
    })

    try {
      expect(hasPendingAuthorizationAttempt()).toBe(true)
      expect(beginAuthorization('/automatic', false, navigate)).toBe(false)
      expect(beginAuthorization('/explicit', true, navigate)).toBe(true)
      expect(navigate).toHaveBeenCalledExactlyOnceWith('/explicit')
    } finally {
      if (original) Object.defineProperty(window, 'sessionStorage', original)
    }
  })
})

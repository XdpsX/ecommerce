import {
  approveCurrentNavigation,
  confirmPendingNavigation,
  isUnloadApproved,
  registerNavigationGuard,
} from './navigationGuard'
import { afterEach, describe, expect, it, vi } from 'vitest'

afterEach(() => {
  vi.useRealTimers()
  window.dispatchEvent(new Event('pageshow'))
})

describe('navigation guards', () => {
  it('awaits guards and stops at the first declined navigation', async () => {
    let release!: (allowed: boolean) => void
    const first = vi.fn(
      () => new Promise<boolean>((resolve) => (release = resolve)),
    )
    const second = vi.fn(() => true)
    const unregisterFirst = registerNavigationGuard(first)
    const unregisterSecond = registerNavigationGuard(second)
    const attempt = confirmPendingNavigation()

    expect(first).toHaveBeenCalledOnce()
    expect(second).not.toHaveBeenCalled()
    release(false)
    await expect(attempt).resolves.toBe(false)
    expect(second).not.toHaveBeenCalled()

    unregisterFirst()
    unregisterSecond()
  })

  it('temporarily approves one browser navigation and restores unload protection', () => {
    vi.useFakeTimers()
    expect(isUnloadApproved()).toBe(false)

    const restore = approveCurrentNavigation()
    expect(isUnloadApproved()).toBe(true)
    restore()
    expect(isUnloadApproved()).toBe(false)

    approveCurrentNavigation()
    vi.advanceTimersByTime(5000)
    expect(isUnloadApproved()).toBe(false)
  })
})

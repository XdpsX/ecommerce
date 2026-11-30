type NavigationGuard = () => boolean | Promise<boolean>

const guards = new Set<NavigationGuard>()
let unloadApprovalReset: (() => void) | undefined

export function registerNavigationGuard(guard: NavigationGuard) {
  guards.add(guard)

  return () => {
    guards.delete(guard)
  }
}

export async function confirmPendingNavigation() {
  for (const guard of [...guards]) {
    if (!(await guard())) return false
  }

  return true
}

export function isUnloadApproved() {
  return unloadApprovalReset !== undefined
}

export function approveCurrentNavigation() {
  unloadApprovalReset?.()
  const reset = () => {
    window.clearTimeout(timeout)
    window.removeEventListener('pageshow', reset)
    unloadApprovalReset = undefined
  }
  const timeout = window.setTimeout(reset, 5000)
  unloadApprovalReset = reset
  window.addEventListener('pageshow', reset, { once: true })

  return reset
}

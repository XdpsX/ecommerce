const pendingAttemptKey = 'backoffice.oidc-attempt-pending'
let navigationStarted = false

export function authorizationUrl(
  returnTo: string,
  locale: string,
  theme: string,
) {
  const parameters = new URLSearchParams({
    ui_locales: locale,
    ui_theme: theme,
  })
  if (returnTo !== '/') parameters.set('returnTo', returnTo)

  return `/oauth2/authorization/identity?${parameters.toString()}`
}

export function hasPendingAuthorizationAttempt() {
  try {
    return window.sessionStorage.getItem(pendingAttemptKey) === '1'
  } catch {
    return true
  }
}

export function beginAuthorization(
  url: string,
  explicit: boolean,
  navigate: (target: string) => void = (target) =>
    window.location.assign(target),
) {
  if (navigationStarted) return true
  try {
    if (!explicit && window.sessionStorage.getItem(pendingAttemptKey))
      return false
    window.sessionStorage.setItem(pendingAttemptKey, '1')
  } catch {
    if (!explicit) return false
  }

  navigationStarted = true
  navigate(url)

  return true
}

export function clearPendingAuthorizationAttempt() {
  navigationStarted = false
  try {
    window.sessionStorage.removeItem(pendingAttemptKey)
  } catch {
    // A confirmed session still clears the in-memory duplicate-navigation guard.
  }
}

export function resetAuthorizationNavigation() {
  navigationStarted = false
}

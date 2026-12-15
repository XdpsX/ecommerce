(() => {
  const page = document.documentElement
  const validTheme = (value) => value === 'light' || value === 'dark'
  const incoming = page.dataset.incomingTheme
  let theme = validTheme(incoming) ? incoming : null
  if (!theme) {
    try {
      const saved = localStorage.getItem('identity.theme')
      if (validTheme(saved)) theme = saved
    } catch {
      // The server-rendered theme is the safe fallback when storage is blocked.
    }
  }
  theme ??= validTheme(page.dataset.theme) ? page.dataset.theme : 'light'
  page.dataset.theme = theme
  if (validTheme(incoming)) {
    try {
      localStorage.setItem('identity.theme', theme)
    } catch {
      // The one-time URL hint still applies to this render when storage is blocked.
    }
  }

  document.addEventListener('DOMContentLoaded', () => {
    const themeButton = document.querySelector('.theme-toggle')
    const updateThemeControl = () => {
      const dark = page.dataset.theme === 'dark'
      themeButton.setAttribute(
        'aria-label',
        dark ? themeButton.dataset.labelDark : themeButton.dataset.labelLight,
      )
      themeButton.querySelector('[data-theme-icon]').textContent = dark ? '☀' : '☾'
    }
    if (themeButton) {
      updateThemeControl()
      themeButton.addEventListener('click', () => {
        page.dataset.theme = page.dataset.theme === 'dark' ? 'light' : 'dark'
        try {
          localStorage.setItem('identity.theme', page.dataset.theme)
        } catch {
          // Theme switching remains available for this page without persistence.
        }
        updateThemeControl()
      })
    }

    const languageKey = 'identity.login-language-focus'
    document.querySelectorAll('[data-locale-control]').forEach((control) => {
      control.addEventListener('click', () => {
        try {
          sessionStorage.setItem(languageKey, control.dataset.localeControl)
        } catch {
          // Locale navigation still works if focus restoration storage is blocked.
        }
      })
    })
    try {
      const language = sessionStorage.getItem(languageKey)
      sessionStorage.removeItem(languageKey)
      if (language === 'en' || language === 'vi') {
        document.querySelector(`[data-locale-control="${language}"]`)?.focus()
      }
    } catch {
      // Locale navigation still works if focus restoration storage is blocked.
    }
  })
})()

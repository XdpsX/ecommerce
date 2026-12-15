import { ThemeSwitcher } from './ThemeSwitcher'
import i18n from '@/app/i18n'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ThemeProvider } from 'next-themes'
import { I18nextProvider } from 'react-i18next'
import { afterEach, describe, expect, it, vi } from 'vitest'

const storageKey = 'backoffice.theme'

function renderSwitcher() {
  return render(
    <ThemeProvider
      attribute="class"
      defaultTheme="light"
      enableSystem={false}
      storageKey={storageKey}
      themes={['light', 'dark']}
    >
      <I18nextProvider i18n={i18n}>
        <ThemeSwitcher />
      </I18nextProvider>
    </ThemeProvider>,
  )
}

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  window.localStorage.removeItem(storageKey)
  document.documentElement.classList.remove('light', 'dark', 'system')
})

describe('ThemeSwitcher', () => {
  it('toggles and persists only explicit light/dark choices', async () => {
    const user = userEvent.setup()
    renderSwitcher()

    await user.click(screen.getByRole('button', { name: 'Use dark theme' }))

    expect(window.localStorage.getItem(storageKey)).toBe('dark')
    expect(document.documentElement).toHaveClass('dark')
    expect(
      screen.getByRole('button', { name: 'Use light theme' }),
    ).toBeInTheDocument()
  })

  it.each(['system', 'sepia'])(
    'falls back to light for a legacy or invalid saved value: %s',
    async (savedTheme) => {
      window.localStorage.setItem(storageKey, savedTheme)
      renderSwitcher()

      expect(
        await screen.findByRole('button', { name: 'Use dark theme' }),
      ).toBeInTheDocument()
      expect(window.localStorage.getItem(storageKey)).toBe('light')
      expect(document.documentElement).toHaveClass('light')
    },
  )

  it('continues to switch themes when browser storage is blocked', async () => {
    vi.spyOn(window.localStorage, 'getItem').mockImplementation(() => {
      throw new DOMException('Storage unavailable')
    })
    vi.spyOn(window.localStorage, 'setItem').mockImplementation(() => {
      throw new DOMException('Storage unavailable')
    })
    const user = userEvent.setup()
    renderSwitcher()

    await user.click(screen.getByRole('button', { name: 'Use dark theme' }))

    expect(document.documentElement).toHaveClass('dark')
    expect(
      screen.getByRole('button', { name: 'Use light theme' }),
    ).toBeInTheDocument()
  })
})

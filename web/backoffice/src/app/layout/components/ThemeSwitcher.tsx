import { Button } from '@/shared/components/ui/button'
import { Moon, Sun } from 'lucide-react'
import { useTheme } from 'next-themes'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'

export function ThemeSwitcher() {
  const { theme, setTheme } = useTheme()
  const { t } = useTranslation('common')
  const isDark = theme === 'dark'

  useEffect(() => {
    if (theme !== 'light' && theme !== 'dark') setTheme('light')
  }, [setTheme, theme])

  return (
    <Button
      aria-label={t(isDark ? 'app.theme.useLight' : 'app.theme.useDark')}
      onClick={() => setTheme(isDark ? 'light' : 'dark')}
      size="icon"
      variant="ghost"
    >
      {isDark ? <Sun aria-hidden="true" /> : <Moon aria-hidden="true" />}
    </Button>
  )
}

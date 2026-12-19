import { useCallback, useLayoutEffect, useState, type ReactNode } from 'react'
import { applyTheme, initTheme, THEME_STORAGE_KEY, ThemeContext, type AppTheme } from './theme'

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [theme, setThemeState] = useState<AppTheme>(() => initTheme())

  useLayoutEffect(() => {
    applyTheme(theme)
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, theme)
    } catch {
      // Ignore storage errors
    }
  }, [theme])

  const setTheme = useCallback((next: AppTheme) => {
    applyTheme(next)
    setThemeState(next)
  }, [])

  const toggleTheme = useCallback(() => {
    setThemeState((current) => {
      const next: AppTheme = current === 'noel' ? 'default' : 'noel'
      applyTheme(next)
      return next
    })
  }, [])

  return (
    <ThemeContext.Provider value={{ theme, isNoel: theme === 'noel', setTheme, toggleTheme }}>
      {children}
    </ThemeContext.Provider>
  )
}

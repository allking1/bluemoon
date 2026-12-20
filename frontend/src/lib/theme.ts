import { createContext, useContext } from 'react'

export type AppTheme = 'noel' | 'default'

export const THEME_STORAGE_KEY = 'bluemoon.theme'

export function getInitialTheme(): AppTheme {
  if (typeof window === 'undefined') return 'default'
  try {
    const stored = window.localStorage.getItem(THEME_STORAGE_KEY)
    if (stored === 'default' || stored === 'noel') return stored
  } catch {
    // Ignore storage errors (private mode / blocked storage)
  }
  return 'default'
}

export function applyTheme(theme: AppTheme): void {
  if (typeof document === 'undefined') return
  document.documentElement.dataset.theme = theme
}

export function initTheme(): AppTheme {
  const theme = getInitialTheme()
  applyTheme(theme)
  return theme
}

export type ThemeContextValue = {
  theme: AppTheme
  isNoel: boolean
  setTheme: (theme: AppTheme) => void
  toggleTheme: () => void
}

export const ThemeContext = createContext<ThemeContextValue | null>(null)

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme must be used within ThemeProvider')
  return ctx
}

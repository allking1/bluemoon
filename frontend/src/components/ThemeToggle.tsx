import { useTranslation } from 'react-i18next'
import { useTheme } from '../lib/theme'
import { SnowflakeIcon, SunIcon } from './icons'

export function ThemeToggle() {
  const { t } = useTranslation()
  const { isNoel, toggleTheme } = useTheme()

  return (
    <button
      type="button"
      className={isNoel ? 'bm-btn bm-theme-toggle bm-theme-toggle--noel' : 'bm-btn bm-theme-toggle'}
      onClick={toggleTheme}
      aria-pressed={isNoel}
      aria-label={t(isNoel ? 'common.themeSwitchToDefault' : 'common.themeSwitchToNoel')}
      title={t(isNoel ? 'common.themeSwitchToDefault' : 'common.themeSwitchToNoel')}
      data-testid="theme-toggle"
    >
      {isNoel ? <SnowflakeIcon size={16} /> : <SunIcon size={16} />}
      <span>{t(isNoel ? 'common.themeNoel' : 'common.themeDefault')}</span>
    </button>
  )
}

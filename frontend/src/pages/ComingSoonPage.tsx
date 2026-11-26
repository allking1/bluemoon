import { useTranslation } from 'react-i18next'
import { usePageTitle } from '../lib/usePageTitle'

export function ComingSoonPage({ titleKey }: { titleKey: string }) {
  const { t } = useTranslation()
  usePageTitle(titleKey)
  return (
    <div className="bm-stack" style={{ gap: 12 }}>
      <h1 className="bm-page-title">{t(titleKey)}</h1>
      <p className="bm-muted">{t('pages.comingSoon')}</p>
    </div>
  )
}

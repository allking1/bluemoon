import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { usePageTitle } from '../lib/usePageTitle'

export function ForbiddenPage() {
  const { t } = useTranslation()
  usePageTitle('pages.forbiddenTitle')
  return (
    <div className="bm-stack" style={{ gap: 12 }}>
      <h1 className="bm-page-title">{t('pages.forbiddenTitle')}</h1>
      <p className="bm-muted">{t('pages.forbiddenBody')}</p>
      <Link to="/">{t('common.backHome')}</Link>
    </div>
  )
}

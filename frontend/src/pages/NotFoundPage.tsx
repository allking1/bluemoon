import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { usePageTitle } from '../lib/usePageTitle'

export function NotFoundPage() {
  const { t } = useTranslation()
  usePageTitle('pages.notFoundTitle')
  return (
    <div className="bm-standalone">
      <main className="bm-card bm-standalone__card" style={{ marginTop: 64 }}>
        <h1 className="bm-page-title" style={{ fontSize: 26 }}>
          {t('pages.notFoundTitle')}
        </h1>
        <p className="bm-muted">{t('pages.notFoundBody')}</p>
        <Link to="/">{t('common.backHome')}</Link>
      </main>
    </div>
  )
}

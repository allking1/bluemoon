import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { usePageTitle } from '../lib/usePageTitle'

/** Nội dung "không tìm thấy" dùng trong khung ứng dụng (vd mã căn/hộ trên URL không hợp lệ). */
export function NotFoundContent() {
  const { t } = useTranslation()
  usePageTitle('pages.notFoundTitle')
  return (
    <div className="bm-stack" style={{ gap: 12 }}>
      <h1 className="bm-page-title">{t('pages.notFoundTitle')}</h1>
      <p className="bm-muted">{t('pages.notFoundBody')}</p>
      <Link to="/">{t('common.backHome')}</Link>
    </div>
  )
}

export function NotFoundPage() {
  return (
    <div className="bm-standalone">
      <main className="bm-card bm-standalone__card" style={{ marginTop: 64 }}>
        <NotFoundContent />
      </main>
    </div>
  )
}

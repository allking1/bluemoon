import { useTranslation } from 'react-i18next'
import { useAuth } from '../auth/useAuth'
import { Alert } from '../components/Alert'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { usePageTitle } from '../lib/usePageTitle'

/** Tài khoản tự đăng ký còn PENDING_VERIFICATION chưa có vai trò nghiệp vụ (L-06). */
export function PendingVerificationPage() {
  const { t } = useTranslation()
  usePageTitle('auth.pending.title')
  const { state, logout } = useAuth()
  const username = state.status === 'authenticated' ? state.user.username : ''

  return (
    <div className="bm-standalone">
      <div className="bm-standalone__top">
        <LanguageSwitcher />
      </div>
      <main className="bm-card bm-standalone__card">
        <h1 className="bm-page-title" style={{ fontSize: 26 }}>
          {t('auth.pending.title')}
        </h1>
        <Alert tone="info">{t('auth.pending.body')}</Alert>
        <p className="bm-muted">{t('auth.pending.signedInAs', { username })}</p>
        <button type="button" className="bm-btn bm-btn--secondary" onClick={() => void logout()}>
          {t('common.logout')}
        </button>
      </main>
    </div>
  )
}

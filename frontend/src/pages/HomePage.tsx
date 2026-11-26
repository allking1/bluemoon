import { useTranslation } from 'react-i18next'
import { useAuth } from '../auth/useAuth'
import { usePageTitle } from '../lib/usePageTitle'

export function HomePage() {
  const { t } = useTranslation()
  usePageTitle('nav.home')
  const { state } = useAuth()
  if (state.status !== 'authenticated') return null
  const { user } = state

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <h1 className="bm-page-title">{t('home.greeting', { name: user.person?.fullName ?? user.username })}</h1>
      <p className="bm-muted">{t('home.intro')}</p>
      <section className="bm-card" style={{ padding: 20 }} aria-labelledby="home-roles">
        <h2 id="home-roles" className="bm-sidebar__group" style={{ padding: 0, marginBottom: 10 }}>
          {t('home.yourRoles')}
        </h2>
        <div className="bm-row">
          {user.roles.map((role) => (
            <span key={role} className="bm-chip">
              {t(`enum.RoleCode.${role}`)}
            </span>
          ))}
        </div>
      </section>
    </div>
  )
}

import { useTranslation } from 'react-i18next'
import { useEffect } from 'react'
import { Link, NavLink, Outlet } from 'react-router'
import { pendingVerifications } from '../api/identity'
import { itemsForRoles, NAV_GROUP_LABELS, type NavGroup } from '../app/navigation'
import { useAuth } from '../auth/useAuth'
import { ChatWidget } from '../components/ChatWidget'
import { MoonIcon } from '../components/icons'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { onVerificationsChanged } from '../lib/events'
import { initials } from '../lib/initials'
import { useQuery } from '../lib/useQuery'

const GROUP_ORDER: readonly NavGroup[] = ['main', 'operations', 'admin']

/** Khung ứng dụng hướng C3: header sáng, sidebar nhóm theo nghiệp vụ (DESIGN.md 7.1). */
export function AppShell() {
  const { t } = useTranslation()
  const { state, logout } = useAuth()
  const isAdmin = state.status === 'authenticated' && state.user.roles.includes('ADMIN')
  // Số đơn xác minh đang chờ cho ADMIN: số việc cần làm nên dùng màu chính, không dùng đỏ (DESIGN.md 3.2).
  const pendingCount = useQuery(
    () => (isAdmin ? pendingVerifications(0, 1).then((page) => page.totalElements) : Promise.resolve(0)),
    [isAdmin],
  )
  const reloadPendingCount = pendingCount.reload
  useEffect(() => onVerificationsChanged(reloadPendingCount), [reloadPendingCount])
  if (state.status !== 'authenticated') return null // RequireAuth đã chặn trước

  const { user } = state
  const displayName = user.person?.fullName ?? user.username
  // Ẩn mục không có quyền chỉ để gọn; server vẫn kiểm tra quyền thật.
  const items = itemsForRoles(user.roles)

  return (
    <div className="bm-app">
      <a className="skip-link" href="#main">
        {t('common.skipToContent')}
      </a>

      <header className="bm-header">
        <Link to="/" className="bm-brand">
          <span className="bm-brand__tile" style={{ color: 'var(--bm-surface)' }}>
            <MoonIcon />
          </span>
          <span className="bm-brand__name">{t('common.appName')}</span>
          <span className="bm-brand__tagline">{t('common.appTagline')}</span>
        </Link>
        <div className="bm-header__account">
          {user.roles.map((role) => (
            <span key={role} className="bm-chip">
              {t(`enum.RoleCode.${role}`)}
            </span>
          ))}
          <span className="bm-avatar" aria-hidden="true">
            {initials(displayName)}
          </span>
          <span>{displayName}</span>
          <LanguageSwitcher />
          <button type="button" className="bm-btn bm-btn--link" onClick={() => void logout()}>
            {t('common.logout')}
          </button>
        </div>
      </header>

      <div className="bm-body">
        <nav className="bm-sidebar" aria-label={t('nav.label')}>
          {GROUP_ORDER.map((group) => {
            const groupItems = items.filter((item) => item.group === group)
            if (groupItems.length === 0) return null
            const labelKey = NAV_GROUP_LABELS[group]
            return (
              <div key={group}>
                {labelKey && <h2 className="bm-sidebar__group">{t(labelKey)}</h2>}
                <ul>
                  {groupItems.map((item) => (
                    <li key={item.path}>
                      <NavLink to={item.path} end={item.path === '/'} className="bm-nav-link">
                        {t(item.labelKey)}
                        {item.path === '/verifications' && (pendingCount.data ?? 0) > 0 && (
                          <span className="bm-count">
                            {pendingCount.data}
                            <span className="sr-only"> {t('nav.pendingSuffix')}</span>
                          </span>
                        )}
                      </NavLink>
                    </li>
                  ))}
                </ul>
              </div>
            )
          })}
        </nav>
        <main id="main" className="bm-main" tabIndex={-1}>
          <Outlet />
        </main>
      </div>
      {user.status === 'ACTIVE' && <ChatWidget key={user.username} />}
    </div>
  )
}

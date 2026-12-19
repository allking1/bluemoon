import { Suspense, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet } from 'react-router'
import { pendingVerifications } from '../api/identity'
import { unreadNotificationCount } from '../api/notification'
import { itemsForRoles, NAV_GROUP_LABELS, type NavGroup } from '../app/navigation'
import { useAuth } from '../auth/useAuth'
import { ChatWidget } from '../components/ChatWidget'
import { BellIcon, MoonIcon } from '../components/icons'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { LoadingRows } from '../components/QueryStates'
import { ThemeToggle } from '../components/ThemeToggle'
import { onNotificationsChanged, onVerificationsChanged } from '../lib/events'
import { initials } from '../lib/initials'
import { useQuery } from '../lib/useQuery'

const GROUP_ORDER: readonly NavGroup[] = ['main', 'operations', 'finance', 'admin']
/** Hộp thư chưa có đẩy thời gian thực (SSE để phase sau, O-13), nên hỏi lại số chưa đọc theo chu kỳ. */
const UNREAD_POLL_MS = 60_000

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
  // Mọi tài khoản đang hoạt động đều có hộp thư (BM-022a).
  const unread = useQuery(() => unreadNotificationCount().then((result) => result.unreadCount), [])
  const reloadUnread = unread.reload
  useEffect(() => {
    const timer = window.setInterval(reloadUnread, UNREAD_POLL_MS)
    const stop = onNotificationsChanged(reloadUnread)
    return () => {
      window.clearInterval(timer)
      stop()
    }
  }, [reloadUnread])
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
          <Link to="/notifications" className="bm-bell" aria-label={t('nav.notificationsUnread', { count: unread.data ?? 0 })}>
            <BellIcon />
            {(unread.data ?? 0) > 0 && (
              <span className="bm-count" aria-hidden="true">
                {(unread.data ?? 0) > 99 ? '99+' : unread.data}
              </span>
            )}
          </Link>
          <span className="bm-avatar" aria-hidden="true">
            {initials(displayName)}
          </span>
          <span>{displayName}</span>
          <ThemeToggle />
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
                      <NavLink to={item.path} end={item.end} className="bm-nav-link">
                        {t(item.labelKey)}
                        {item.path === '/verifications' && (pendingCount.data ?? 0) > 0 && (
                          <span className="bm-count">
                            {pendingCount.data}
                            <span className="sr-only"> {t('nav.pendingSuffix')}</span>
                          </span>
                        )}
                        {item.path === '/notifications' && (unread.data ?? 0) > 0 && (
                          <span className="bm-count">
                            {unread.data}
                            <span className="sr-only"> {t('nav.unreadSuffix')}</span>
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
          <Suspense fallback={<LoadingRows />}>
            <Outlet />
          </Suspense>
        </main>
      </div>
      {user.status === 'ACTIVE' && <ChatWidget key={user.username} />}
    </div>
  )
}

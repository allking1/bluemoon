import { Suspense, useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet } from 'react-router'
import { pendingVerifications } from '../api/identity'
import { unreadNotificationCount } from '../api/notification'
import { itemsForRoles, NAV_GROUP_LABELS, type NavGroup } from '../app/navigation'
import { useAuth } from '../auth/useAuth'
import { AccountMenu } from '../components/AccountMenu'
import { ChatWidget } from '../components/ChatWidget'
import { NavIcon } from '../components/NavIcon'
import { BellIcon, MoonIcon, SantaHatIcon } from '../components/icons'
import { LoadingRows } from '../components/QueryStates'
import { onNotificationsChanged, onVerificationsChanged } from '../lib/events'
import { useQuery } from '../lib/useQuery'

const GROUP_ORDER: readonly NavGroup[] = ['main', 'operations', 'finance', 'admin']
/** Hộp thư chưa có đẩy thời gian thực (SSE để phase sau, O-13), nên hỏi lại số chưa đọc theo chu kỳ. */
const UNREAD_POLL_MS = 60_000

/** Khung ứng dụng hướng C3: header sáng, sidebar nhóm theo nghiệp vụ (DESIGN.md 7.1). */
export function AppShell() {
  const { t } = useTranslation()
  const { state, logout } = useAuth()
  const username = state.status === 'authenticated' ? state.user.username : ''
  const isAdmin = state.status === 'authenticated' && state.user.roles.includes('ADMIN')
  // Số đơn xác minh đang chờ cho ADMIN: số việc cần làm nên dùng màu chính, không dùng đỏ (DESIGN.md 3.2).
  const pendingCount = useQuery(
    () => (isAdmin ? pendingVerifications(0, 1).then((page) => page.totalElements) : Promise.resolve(0)),
    [username, isAdmin],
  )
  const reloadPendingCount = pendingCount.reload
  useEffect(() => onVerificationsChanged(reloadPendingCount), [reloadPendingCount])
  // Mọi tài khoản đang hoạt động đều có hộp thư (BM-022a).
  const unread = useQuery(() => unreadNotificationCount().then((result) => result.unreadCount), [username])
  const reloadUnread = unread.reload
  useEffect(() => {
    const timer = window.setInterval(reloadUnread, UNREAD_POLL_MS)
    const stop = onNotificationsChanged(reloadUnread)
    return () => {
      window.clearInterval(timer)
      stop()
    }
  }, [reloadUnread])
  // Sidebar dính ngay dưới header khi cuộn: đo chiều cao thật của header (có thể đổi khi đổi ngôn ngữ/cỡ màn hình).
  const headerRef = useRef<HTMLElement>(null)
  useEffect(() => {
    const header = headerRef.current
    if (!header) return
    const update = () => document.documentElement.style.setProperty('--bm-header-height', `${header.offsetHeight}px`)
    update()
    const observer = new ResizeObserver(update)
    observer.observe(header)
    return () => observer.disconnect()
  }, [state.status])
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

      <header className="bm-header" ref={headerRef}>
        <Link to="/" className="bm-brand">
          <span className="bm-brand__tile" style={{ color: 'var(--bm-surface)' }}>
            <MoonIcon />
            <SantaHatIcon className="bm-brand__hat" />
          </span>
          <span className="bm-brand__name">{t('common.appName')}</span>
          <span className="bm-brand__tagline">{t('common.appTagline')}</span>
        </Link>
        <div className="bm-header__account">
          <AccountMenu displayName={displayName} onLogout={() => void logout()} />
          <Link to="/notifications" className="bm-bell" aria-label={t('nav.notificationsUnread', { count: unread.data ?? 0 })}>
            <BellIcon />
            {(unread.data ?? 0) > 0 && (
              <span className="bm-count" aria-hidden="true">
                {(unread.data ?? 0) > 99 ? '99+' : unread.data}
              </span>
            )}
          </Link>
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
                        <span className="bm-nav-link__label">
                          <NavIcon path={item.path} />
                          {t(item.labelKey)}
                        </span>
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

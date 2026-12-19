import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import type { RoleCode } from '../api/auth'
import { searchInvoices } from '../api/billing'
import { searchCampaigns } from '../api/contribution'
import { pendingVerifications, searchPersons } from '../api/identity'
import { unreadNotificationCount } from '../api/notification'
import { searchUnits } from '../api/property'
import { searchHouseholds } from '../api/residency'
import { hasAnyRole } from '../app/navigation'
import type { PlainKey } from '../i18n/keys'
import { useAuth } from '../auth/useAuth'
import { currentMonth } from '../lib/dates'
import { formatCount } from '../lib/format'
import { usePageTitle } from '../lib/usePageTitle'
import { useQuery } from '../lib/useQuery'
import { ResidentOverview } from './home/ResidentOverview'

type Stat = {
  key: string
  labelKey: PlainKey
  to: string | ((roles: readonly RoleCode[]) => string)
  roles: readonly RoleCode[]
  load: () => Promise<number>
}

// Số liệu thật lấy từ totalElements của API danh sách (size=1), không có số minh họa.
const STATS: readonly Stat[] = [
  { key: 'units', labelKey: 'home.stats.units', to: '/units', roles: ['MANAGER', 'ACCOUNTANT'], load: async () => (await searchUnits({ page: 0, size: 1 })).totalElements },
  { key: 'draftUnits', labelKey: 'home.stats.draftUnits', to: '/units?status=DRAFT', roles: ['MANAGER', 'ACCOUNTANT'], load: async () => (await searchUnits({ status: 'DRAFT', page: 0, size: 1 })).totalElements },
  { key: 'households', labelKey: 'home.stats.activeHouseholds', to: '/households', roles: ['MANAGER', 'ACCOUNTANT'], load: async () => (await searchHouseholds({ status: 'ACTIVE', page: 0, size: 1 })).totalElements },
  { key: 'draftInvoices', labelKey: 'home.stats.draftInvoices', to: '/invoices', roles: ['ACCOUNTANT'], load: async () => (await searchInvoices({ billingMonth: currentMonth(), status: 'DRAFT', page: 0, size: 1 })).totalElements },
  {
    key: 'openCampaigns',
    labelKey: 'home.stats.openCampaigns',
    to: (roles) => (hasAnyRole(roles, ['MANAGER', 'ACCOUNTANT']) ? '/campaigns' : '/my-campaigns'),
    roles: ['MANAGER', 'ACCOUNTANT', 'USER'],
    load: async () => (await searchCampaigns({ status: 'OPEN', page: 0, size: 1 })).totalElements,
  },
  { key: 'persons', labelKey: 'home.stats.persons', to: '/persons', roles: ['MANAGER', 'ADMIN', 'ACCOUNTANT'], load: async () => (await searchPersons({ page: 0, size: 1 })).totalElements },
  { key: 'pending', labelKey: 'home.stats.pendingVerifications', to: '/verifications', roles: ['ADMIN'], load: async () => (await pendingVerifications(0, 1)).totalElements },
  // Cư dân xem thông báo mới ở khối tổng quan riêng (ResidentOverview), không cần ô đếm.
  { key: 'unread', labelKey: 'home.stats.unreadNotifications', to: '/notifications', roles: ['ADMIN', 'MANAGER', 'ACCOUNTANT'], load: async () => (await unreadNotificationCount()).unreadCount },
]

export function HomePage() {
  const { t } = useTranslation()
  usePageTitle('nav.home')
  const { state } = useAuth()
  const roles = state.status === 'authenticated' ? state.user.roles : []
  const visible = STATS.filter((stat) => hasAnyRole(roles, stat.roles))
  const stats = useQuery(
    () => Promise.all(visible.map((stat) => stat.load().catch(() => null))),
    [visible.map((stat) => stat.key).join()],
  )
  if (state.status !== 'authenticated') return null
  const { user } = state

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <h1 className="bm-page-title">{t('home.greeting', { name: user.person?.fullName ?? user.username })}</h1>
      <p className="bm-muted">{t('home.intro')}</p>
      {!hasAnyRole(roles, ['ADMIN', 'MANAGER', 'ACCOUNTANT']) && user.roles.includes('USER') && <ResidentOverview linked={user.person !== null} />}
      {visible.length > 0 && (
        <section aria-labelledby="home-stats">
          <h2 id="home-stats" className="sr-only">
            {t('home.statsTitle')}
          </h2>
          <div className="bm-stats">
            {visible.map((stat, index) => {
              const value = stats.data?.[index]
              const target = typeof stat.to === 'function' ? stat.to(roles) : stat.to
              return (
                <Link key={stat.key} to={target} className="bm-card bm-stat">
                  <span className="bm-muted">{t(stat.labelKey)}</span>
                  <span className="bm-stat__value">
                    {value === undefined ? '…' : value === null ? '—' : formatCount(value)}
                  </span>
                </Link>
              )
            })}
          </div>
        </section>
      )}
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

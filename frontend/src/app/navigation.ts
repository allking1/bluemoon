import type { RoleCode } from '../api/auth'
import type { PlainKey } from '../i18n/keys'

export type NavGroup = 'main' | 'operations' | 'finance' | 'admin'

export type NavItem = {
  path: string
  labelKey: PlainKey
  group: NavGroup
  /** Vai trò được thấy mục này, theo ma trận quyền trong docs/api/*.md. */
  roles: readonly RoleCode[]
  /** Ẩn mục khỏi menu nếu người dùng có bất kỳ vai trò nào trong danh sách này. */
  excludeRoles?: readonly RoleCode[]
  /** Chỉ đánh dấu đang mở khi đúng đường dẫn này (có mục khác nằm dưới cùng tiền tố). */
  end?: boolean
}

const ALL_ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const STAFF: readonly RoleCode[] = ['MANAGER', 'ACCOUNTANT']
const NON_RESIDENT: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT']

// Sở hữu và người chịu phí không có danh sách toàn hệ thống (API theo từng căn),
// nên nằm trong trang chi tiết căn thay vì là một mục menu riêng.
export const NAV_ITEMS: readonly NavItem[] = [
  { path: '/', labelKey: 'nav.home', group: 'main', roles: ALL_ROLES, end: true },
  { path: '/notifications', labelKey: 'nav.notifications', group: 'main', roles: ALL_ROLES, end: true },
  { path: '/my-parking-cards', labelKey: 'parking.mine', group: 'main', roles: ['USER'], excludeRoles: NON_RESIDENT },
  { path: '/my-household', labelKey: 'nav.myHousehold', group: 'main', roles: ['USER'], excludeRoles: NON_RESIDENT },
  { path: '/my-units', labelKey: 'nav.myUnits', group: 'main', roles: ['USER'], excludeRoles: NON_RESIDENT },
  { path: '/my-invoices', labelKey: 'nav.myInvoices', group: 'main', roles: ['USER'], excludeRoles: NON_RESIDENT },
  { path: '/my-campaigns', labelKey: 'nav.myCampaigns', group: 'main', roles: ['USER'], excludeRoles: NON_RESIDENT },
  { path: '/profile', labelKey: 'nav.profile', group: 'main', roles: ALL_ROLES },
  { path: '/units', labelKey: 'nav.units', group: 'operations', roles: STAFF },
  { path: '/parking-cards', labelKey: 'parking.title', group: 'operations', roles: STAFF },
  { path: '/households', labelKey: 'nav.households', group: 'operations', roles: STAFF },
  { path: '/invoices', labelKey: 'nav.invoices', group: 'finance', roles: STAFF },
  { path: '/payments', labelKey: 'nav.payments', group: 'finance', roles: STAFF },
  { path: '/campaigns', labelKey: 'nav.campaigns', group: 'finance', roles: STAFF },
  { path: '/fee-types', labelKey: 'nav.feeTypes', group: 'finance', roles: STAFF },
  { path: '/reports', labelKey: 'nav.reports', group: 'finance', roles: STAFF },
  { path: '/persons', labelKey: 'nav.persons', group: 'admin', roles: ['MANAGER', 'ADMIN', 'ACCOUNTANT'] },
  { path: '/notifications/manage', labelKey: 'nav.manageNotifications', group: 'admin', roles: ['ADMIN', 'MANAGER', 'ACCOUNTANT'] },
  { path: '/verifications', labelKey: 'nav.verifications', group: 'admin', roles: ['ADMIN'] },
  { path: '/accounts', labelKey: 'nav.accounts', group: 'admin', roles: ['ADMIN'] },
]

export const NAV_GROUP_LABELS: Record<NavGroup, PlainKey | null> = {
  main: null,
  operations: 'nav.groupOperations',
  finance: 'nav.groupFinance',
  admin: 'nav.groupAdmin',
}

export function itemsForRoles(roles: readonly RoleCode[]): NavItem[] {
  return NAV_ITEMS.filter(
    (item) =>
      item.roles.some((role) => roles.includes(role)) &&
      !(item.excludeRoles?.some((role) => roles.includes(role)) ?? false),
  )
}

export const hasAnyRole = (roles: readonly RoleCode[], wanted: readonly RoleCode[]) =>
  wanted.some((role) => roles.includes(role))

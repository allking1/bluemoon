import type { RoleCode } from '../api/auth'

export type NavGroup = 'main' | 'operations' | 'admin'

export type NavItem = {
  path: string
  labelKey: string
  group: NavGroup
  /** Vai trò được thấy mục này, theo ma trận quyền trong docs/api/*.md. */
  roles: readonly RoleCode[]
}

const ALL_ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']

export const NAV_ITEMS: readonly NavItem[] = [
  { path: '/', labelKey: 'nav.home', group: 'main', roles: ALL_ROLES },
  { path: '/profile', labelKey: 'nav.profile', group: 'main', roles: ALL_ROLES },
  { path: '/units', labelKey: 'nav.units', group: 'operations', roles: ['MANAGER', 'ACCOUNTANT'] },
  { path: '/ownerships', labelKey: 'nav.ownerships', group: 'operations', roles: ['MANAGER', 'ACCOUNTANT'] },
  { path: '/households', labelKey: 'nav.households', group: 'operations', roles: ['MANAGER', 'ACCOUNTANT'] },
  { path: '/persons', labelKey: 'nav.persons', group: 'admin', roles: ['MANAGER', 'ADMIN'] },
  { path: '/verifications', labelKey: 'nav.verifications', group: 'admin', roles: ['ADMIN'] },
  { path: '/accounts', labelKey: 'nav.accounts', group: 'admin', roles: ['ADMIN'] },
]

export const NAV_GROUP_LABELS: Record<NavGroup, string | null> = {
  main: null,
  operations: 'nav.groupOperations',
  admin: 'nav.groupAdmin',
}

export function itemsForRoles(roles: readonly RoleCode[]): NavItem[] {
  return NAV_ITEMS.filter((item) => item.roles.some((role) => roles.includes(role)))
}

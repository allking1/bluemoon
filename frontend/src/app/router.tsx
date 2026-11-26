import type { ReactNode } from 'react'
import { createBrowserRouter } from 'react-router'
import { RequireAuth } from '../auth/RequireAuth'
import { AppShell } from '../layout/AppShell'
import { AccountsPage } from '../pages/accounts/AccountsPage'
import { HomePage } from '../pages/HomePage'
import { HouseholdDetailPage } from '../pages/households/HouseholdDetailPage'
import { HouseholdsPage } from '../pages/households/HouseholdsPage'
import { LoginPage } from '../pages/LoginPage'
import { NotFoundContent, NotFoundPage } from '../pages/NotFoundPage'
import { PendingVerificationPage } from '../pages/PendingVerificationPage'
import { PersonsPage } from '../pages/persons/PersonsPage'
import { ProfilePage } from '../pages/ProfilePage'
import { RegisterPage } from '../pages/RegisterPage'
import { UnitDetailPage } from '../pages/units/UnitDetailPage'
import { UnitsPage } from '../pages/units/UnitsPage'
import { VerificationsPage } from '../pages/verifications/VerificationsPage'
import { NAV_ITEMS } from './navigation'

/** Bọc route bằng đúng danh sách vai trò của mục menu tương ứng, để menu và route không lệch nhau. */
function guarded(path: string, element: ReactNode) {
  const item = NAV_ITEMS.find((entry) => entry.path === path)
  return <RequireAuth roles={item?.roles}>{element}</RequireAuth>
}

export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  { path: '/register', element: <RegisterPage /> },
  {
    element: <RequireAuth />,
    children: [
      { path: '/pending', element: <PendingVerificationPage /> },
      {
        path: '/',
        element: <AppShell />,
        children: [
          { index: true, element: <HomePage /> },
          { path: 'profile', element: <ProfilePage /> },
          { path: 'units', element: guarded('/units', <UnitsPage />) },
          { path: 'units/:unitId', element: guarded('/units', <UnitDetailPage />) },
          { path: 'households', element: guarded('/households', <HouseholdsPage />) },
          { path: 'households/:householdId', element: guarded('/households', <HouseholdDetailPage />) },
          { path: 'persons', element: guarded('/persons', <PersonsPage />) },
          { path: 'verifications', element: guarded('/verifications', <VerificationsPage />) },
          { path: 'accounts', element: guarded('/accounts', <AccountsPage />) },
          { path: '*', element: <NotFoundContent /> },
        ],
      },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])

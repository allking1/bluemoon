import type { ReactNode } from 'react'
import { createBrowserRouter } from 'react-router'
import { RequireAuth } from '../auth/RequireAuth'
import { AppShell } from '../layout/AppShell'
import { HomePage } from '../pages/HomePage'
import { LoginPage } from '../pages/LoginPage'
import { NotFoundContent, NotFoundPage } from '../pages/NotFoundPage'
import { PendingVerificationPage } from '../pages/PendingVerificationPage'
import { RegisterPage } from '../pages/RegisterPage'
import {
  AccountsPage,
  CampaignDetailPage,
  CampaignsPage,
  FeeTypeDetailPage,
  FeeTypesPage,
  HouseholdDetailPage,
  HouseholdsPage,
  InboxPage,
  InvoiceDetailPage,
  InvoicesPage,
  ManageNotificationsPage,
  MyHouseholdPage,
  MyInvoicesPage,
  MyUnitsPage,
  PaymentDetailPage,
  PaymentsPage,
  ParkingCardsPage,
  PersonsPage,
  ProfilePage,
  ReportsPage,
  UnitDetailPage,
  UnitsPage,
  VerificationsPage,
} from './lazyPages'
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
          { path: 'notifications', element: <InboxPage /> },
          { path: 'notifications/manage', element: guarded('/notifications/manage', <ManageNotificationsPage />) },
          { path: 'my-parking-cards', element: guarded('/my-parking-cards', <ParkingCardsPage resident />) },
          { path: 'parking-cards', element: guarded('/parking-cards', <ParkingCardsPage />) },
          { path: 'my-household', element: guarded('/my-household', <MyHouseholdPage />) },
          { path: 'my-invoices', element: guarded('/my-invoices', <MyInvoicesPage />) },
          { path: 'my-invoices/:invoiceId', element: guarded('/my-invoices', <InvoiceDetailPage view="resident" />) },
          { path: 'my-campaigns', element: guarded('/my-campaigns', <CampaignsPage view="resident" />) },
          { path: 'my-campaigns/:campaignId', element: guarded('/my-campaigns', <CampaignDetailPage view="resident" />) },
          { path: 'my-units', element: guarded('/my-units', <MyUnitsPage />) },
          { path: 'units', element: guarded('/units', <UnitsPage />) },
          { path: 'units/:unitId', element: guarded('/units', <UnitDetailPage />) },
          { path: 'households', element: guarded('/households', <HouseholdsPage />) },
          { path: 'households/:householdId', element: guarded('/households', <HouseholdDetailPage />) },
          { path: 'invoices', element: guarded('/invoices', <InvoicesPage />) },
          { path: 'invoices/:invoiceId', element: guarded('/invoices', <InvoiceDetailPage view="staff" />) },
          { path: 'payments', element: guarded('/payments', <PaymentsPage />) },
          { path: 'payments/:paymentId', element: guarded('/payments', <PaymentDetailPage />) },
          { path: 'campaigns', element: guarded('/campaigns', <CampaignsPage />) },
          { path: 'campaigns/:campaignId', element: guarded('/campaigns', <CampaignDetailPage />) },
          { path: 'fee-types', element: guarded('/fee-types', <FeeTypesPage />) },
          { path: 'fee-types/:feeTypeId', element: guarded('/fee-types', <FeeTypeDetailPage />) },
          { path: 'reports', element: guarded('/reports', <ReportsPage />) },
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

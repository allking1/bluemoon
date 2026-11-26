import { createBrowserRouter } from 'react-router'
import { RequireAuth } from '../auth/RequireAuth'
import { AppShell } from '../layout/AppShell'
import { ComingSoonPage } from '../pages/ComingSoonPage'
import { HomePage } from '../pages/HomePage'
import { LoginPage } from '../pages/LoginPage'
import { NotFoundPage } from '../pages/NotFoundPage'
import { PendingVerificationPage } from '../pages/PendingVerificationPage'
import { NAV_ITEMS } from './navigation'

export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  {
    element: <RequireAuth />,
    children: [
      { path: '/pending', element: <PendingVerificationPage /> },
      {
        path: '/',
        element: <AppShell />,
        children: [
          { index: true, element: <HomePage /> },
          // Các màn hình nghiệp vụ chưa làm: giữ chỗ để điều hướng và phân quyền đã đúng từ bây giờ.
          ...NAV_ITEMS.filter((item) => item.path !== '/').map((item) => ({
            path: item.path.slice(1),
            element: (
              <RequireAuth roles={item.roles}>
                <ComingSoonPage titleKey={item.labelKey} />
              </RequireAuth>
            ),
          })),
        ],
      },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])

import type { ReactNode } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router'
import type { RoleCode } from '../api/auth'
import { FullPageLoading } from '../components/FullPageLoading'
import { ForbiddenPage } from '../pages/ForbiddenPage'
import { useAuth } from './useAuth'

type Props = { roles?: readonly RoleCode[]; children?: ReactNode }

/**
 * Chặn route theo trạng thái phiên, trạng thái tài khoản và vai trò.
 * Đây chỉ là trải nghiệm người dùng; server vẫn là nơi kiểm tra quyền thật (DESIGN.md 7.1).
 */
export function RequireAuth({ roles, children }: Props) {
  const { state } = useAuth()
  const location = useLocation()

  if (state.status === 'loading') return <FullPageLoading />
  if (state.status === 'anonymous') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }

  const { user } = state
  if (user.status === 'PENDING_VERIFICATION' && location.pathname !== '/pending') {
    return <Navigate to="/pending" replace />
  }
  if (user.status !== 'PENDING_VERIFICATION' && location.pathname === '/pending') {
    return <Navigate to="/" replace />
  }
  if (roles && !roles.some((role) => user.roles.includes(role))) return <ForbiddenPage />

  return children ?? <Outlet />
}

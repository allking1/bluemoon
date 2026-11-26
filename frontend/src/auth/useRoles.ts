import type { RoleCode } from '../api/auth'
import { useAuth } from './useAuth'

/** Vai trò của tài khoản đang đăng nhập; mảng rỗng nếu chưa đăng nhập. */
export function useRoles(): readonly RoleCode[] {
  const { state } = useAuth()
  return state.status === 'authenticated' ? state.user.roles : []
}

/** Quyền ghi của property/residency chỉ dành cho MANAGER (docs/api/property.md, residency.md). */
export function useIsManager(): boolean {
  return useRoles().includes('MANAGER')
}

/** Vai trò được gọi GET /persons/{id}. Kế toán chưa có quyền này nên chỉ thấy mã người. */
export function useCanReadPersons(): boolean {
  return useRoles().some((role) => role === 'MANAGER' || role === 'ADMIN')
}

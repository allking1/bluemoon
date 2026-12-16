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

/** Vai trò được gọi GET /persons/{id}: ban quản lý, quản trị và kế toán (docs/api/identity.md mục 4). */
export function useCanReadPersons(): boolean {
  return useRoles().some((role) => role === 'MANAGER' || role === 'ADMIN' || role === 'ACCOUNTANT')
}

/** Tạo/sửa hồ sơ người chỉ dành cho MANAGER và ADMIN; kế toán chỉ xem. */
export function useCanWritePersons(): boolean {
  return useRoles().some((role) => role === 'MANAGER' || role === 'ADMIN')
}

/** Lập hóa đơn, ghi nhận và hủy khoản thu chỉ dành cho kế toán (docs/api/billing.md, collection.md). */
export function useIsAccountant(): boolean {
  return useRoles().includes('ACCOUNTANT')
}

// Contract: docs/api/identity.md mục 2.
import { apiRequest, setAccessToken } from './client'

export type RoleCode = 'ADMIN' | 'MANAGER' | 'ACCOUNTANT' | 'USER'
export type AccountStatus = 'PENDING_VERIFICATION' | 'ACTIVE' | 'DISABLED'

export type AuthPerson = {
  fullName: string
  identityNumber: string | null
  phoneNumber: string | null
  email: string | null
}

export type AuthUser = {
  username: string
  status: AccountStatus
  roles: RoleCode[]
  person: AuthPerson | null
}

export type AuthResponse = {
  accessToken: string
  expiresIn: number
  refreshToken: string
  user: AuthUser
}

export async function login(username: string, password: string): Promise<AuthResponse> {
  const data = await apiRequest<AuthResponse>('/auth/login', { method: 'POST', json: { username, password } })
  setAccessToken(data.accessToken)
  return data
}

/** Đăng xuất phiên hiện tại. Backend thu hồi refresh token và xóa cookie. */
export async function logout(): Promise<void> {
  try {
    await apiRequest<unknown>('/auth/logout', { method: 'POST' })
  } finally {
    setAccessToken(null)
  }
}

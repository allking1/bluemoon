import { createContext } from 'react'
import type { AuthUser } from '../api/auth'

export type AuthState =
  | { status: 'loading' }
  | { status: 'anonymous'; notice?: SessionNotice }
  | { status: 'authenticated'; user: AuthUser }

/** Lý do phiên kết thúc, hiện ở trang đăng nhập. */
export type SessionNotice =
  | 'sessionExpired'
  | 'loggedOut'
  | 'logoutFailed'
  | 'accountSwitched'
  | 'passwordChanged'
  | 'loggedOutAll'

export type AuthContextValue = {
  state: AuthState
  login: (username: string, password: string) => Promise<void>
  logout: () => Promise<void>
  /** Kết thúc phiên phía client sau khi server đã thu hồi token (đổi mật khẩu, đăng xuất mọi nơi). */
  endSession: (notice: SessionNotice) => void
  /** Chỉ cho phép giữ đường dẫn quay lại sau đăng nhập nếu cùng người dùng cũ đăng nhập lại. */
  canRestorePathAfterLogin: boolean
}

export const AuthContext = createContext<AuthContextValue | null>(null)

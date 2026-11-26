import { createContext } from 'react'
import type { AuthUser } from '../api/auth'

export type AuthState =
  | { status: 'loading' }
  | { status: 'anonymous'; notice?: 'sessionExpired' | 'loggedOut' }
  | { status: 'authenticated'; user: AuthUser }

export type AuthContextValue = {
  state: AuthState
  login: (username: string, password: string) => Promise<void>
  logout: () => Promise<void>
}

export const AuthContext = createContext<AuthContextValue | null>(null)

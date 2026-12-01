import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as apiLogin, logout as apiLogout } from '../api/auth'
import { refreshSession, setAccessToken, setSessionExpiredHandler } from '../api/client'
import { AuthContext, type AuthState, type SessionNotice } from './context'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading' })

  useEffect(() => {
    let active = true
    setSessionExpiredHandler(() => setState({ status: 'anonymous', notice: 'sessionExpired' }))
    // Khôi phục phiên sau khi tải lại trang. StrictMode gọi effect hai lần, nhưng refreshSession
    // gộp các lần gọi đồng thời nên chỉ có một request refresh được gửi.
    void refreshSession().then((data) => {
      if (active) setState(data ? { status: 'authenticated', user: data.user } : { status: 'anonymous' })
    })
    return () => {
      active = false
      setSessionExpiredHandler(null)
    }
  }, [])

  const login = useCallback(async (username: string, password: string) => {
    const data = await apiLogin(username, password)
    setState({ status: 'authenticated', user: data.user })
  }, [])

  const logout = useCallback(async () => {
    try {
      await apiLogout()
    } finally {
      setState({ status: 'anonymous', notice: 'loggedOut' })
    }
  }, [])

  const endSession = useCallback((notice: SessionNotice) => {
    setAccessToken(null)
    setState({ status: 'anonymous', notice })
  }, [])

  const value = useMemo(() => ({ state, login, logout, endSession }), [state, login, logout, endSession])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as apiLogin, logout as apiLogout } from '../api/auth'
import { refreshSession, setAccessToken, setSessionExpiredHandler } from '../api/client'
import { clearLookupCaches } from '../lib/lookups'
import { announceSessionChange, hardReload, onSessionChangedElsewhere, rememberNotice, takeNotice } from '../lib/session'
import { AuthContext, type AuthState, type SessionNotice } from './context'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading' })

  useEffect(() => {
    let active = true
    setSessionExpiredHandler(() => setState({ status: 'anonymous', notice: 'sessionExpired' }))
    // Khôi phục phiên sau khi tải lại trang. StrictMode gọi effect hai lần, nhưng refreshSession
    // gộp các lần gọi đồng thời nên chỉ có một request refresh được gửi.
    void refreshSession().then((data) => {
      if (active) setState(data ? { status: 'authenticated', user: data.user } : { status: 'anonymous', notice: takeNotice() })
    })
    // Tab khác đăng nhập tài khoản khác hoặc đăng xuất: cookie refresh đã đổi, tải lại để không hiện dữ liệu cũ.
    const stopListening = onSessionChangedElsewhere(() => hardReload('/'))
    return () => {
      active = false
      setSessionExpiredHandler(null)
      stopListening()
    }
  }, [])

  const login = useCallback(async (username: string, password: string) => {
    const data = await apiLogin(username, password)
    clearLookupCaches()
    announceSessionChange()
    setState({ status: 'authenticated', user: data.user })
  }, [])

  // Kết thúc phiên luôn tải lại trang: xóa sạch dữ liệu của tài khoản vừa dùng trước khi người khác đăng nhập.
  const finish = useCallback((notice: SessionNotice) => {
    setAccessToken(null)
    rememberNotice(notice)
    announceSessionChange()
    hardReload('/login')
  }, [])

  const logout = useCallback(async () => {
    try {
      await apiLogout()
    } finally {
      finish('loggedOut')
    }
  }, [finish])

  const endSession = useCallback((notice: SessionNotice) => finish(notice), [finish])

  const value = useMemo(() => ({ state, login, logout, endSession }), [state, login, logout, endSession])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

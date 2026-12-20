import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { login as apiLogin, logout as apiLogout } from '../api/auth'
import { refreshSession, setAccessToken, setRefreshHandler, setSessionExpiredHandler } from '../api/client'
import { clearLookupCaches } from '../lib/lookups'
import { announceSessionChange, hardReload, onSessionChangedElsewhere, rememberNotice, takeNotice } from '../lib/session'
import { AuthContext, type AuthState, type SessionNotice } from './context'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading' })
  const currentUsernameRef = useRef<string | null>(null)
  const lastExpiredUsernameRef = useRef<string | null>(null)
  const [canRestorePathAfterLogin, setCanRestorePathAfterLogin] = useState(false)

  useEffect(() => {
    let active = true
    // Hết phiên: giữ trang đang xem để cùng người đăng nhập lại thì quay về đúng chỗ.
    setSessionExpiredHandler(() => {
      if (!active) return
      lastExpiredUsernameRef.current = currentUsernameRef.current
      currentUsernameRef.current = null
      setCanRestorePathAfterLogin(false)
      clearLookupCaches()
      setAccessToken(null)
      setState({ status: 'anonymous', notice: 'sessionExpired' })
    })
    setRefreshHandler((data) => {
      const previous = currentUsernameRef.current
      if (previous !== null && previous !== data.user.username) {
        // Cookie refresh đã bị tab khác đổi sang tài khoản khác: bỏ token mới, tải lại về trang tổng quan của tài khoản đó.
        if (active) hardReload('/')
        return false
      }
      currentUsernameRef.current = data.user.username
      if (active) setState({ status: 'authenticated', user: data.user })
      return true
    })
    // Khôi phục phiên sau khi tải lại trang. StrictMode gọi effect hai lần, nhưng refreshSession
    // gộp các lần gọi đồng thời nên chỉ có một request refresh được gửi.
    void refreshSession().then((data) => {
      if (!active) return
      if (data) {
        currentUsernameRef.current = data.user.username
        setState({ status: 'authenticated', user: data.user })
      } else {
        currentUsernameRef.current = null
        setState({ status: 'anonymous', notice: takeNotice() })
      }
    })
    // Tab khác đăng nhập tài khoản khác hoặc đăng xuất: cookie refresh đã đổi, tải lại để không hiện dữ liệu cũ.
    const stopListening = onSessionChangedElsewhere(() => hardReload('/'))
    return () => {
      active = false
      setSessionExpiredHandler(null)
      setRefreshHandler(null)
      stopListening()
    }
  }, [])

  const login = useCallback(async (username: string, password: string) => {
    clearLookupCaches()
    const data = await apiLogin(username, password)
    // Chỉ quay lại trang cũ khi đúng người vừa hết phiên đăng nhập lại; đổi tài khoản thì về trang tổng quan.
    setCanRestorePathAfterLogin(lastExpiredUsernameRef.current === data.user.username)
    lastExpiredUsernameRef.current = null
    currentUsernameRef.current = data.user.username
    announceSessionChange()
    setState({ status: 'authenticated', user: data.user })
  }, [])

  // Kết thúc phiên luôn tải lại trang: xóa sạch dữ liệu của tài khoản vừa dùng trước khi người khác đăng nhập.
  const finish = useCallback((notice: SessionNotice) => {
    currentUsernameRef.current = null
    setAccessToken(null)
    rememberNotice(notice)
    announceSessionChange()
    hardReload('/login')
  }, [])

  const logout = useCallback(async () => {
    let failed = false
    try {
      await apiLogout()
    } catch {
      failed = true
    } finally {
      finish(failed ? 'logoutFailed' : 'loggedOut')
    }
  }, [finish])

  const endSession = useCallback((notice: SessionNotice) => finish(notice), [finish])

  const value = useMemo(
    () => ({ state, login, logout, endSession, canRestorePathAfterLogin }),
    [state, login, logout, endSession, canRestorePathAfterLogin],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

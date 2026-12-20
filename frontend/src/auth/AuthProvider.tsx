import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { login as apiLogin, logout as apiLogout } from '../api/auth'
import { refreshSession, setAccessToken, setRefreshHandler, setSessionExpiredHandler } from '../api/client'
import { clearAllLookups } from '../lib/lookups'
import { AuthContext, type AuthState, type SessionNotice } from './context'

const AUTH_CHANNEL_NAME = 'bluemoon-auth'
const AUTH_STORAGE_EVENT_KEY = 'bluemoon-auth-event'

type AuthSyncMessage =
  | { type: 'login'; username: string; at: number }
  | { type: 'logout'; at: number }

function broadcastAuthEvent(message: AuthSyncMessage) {
  if (typeof BroadcastChannel !== 'undefined') {
    const channel = new BroadcastChannel(AUTH_CHANNEL_NAME)
    channel.postMessage(message)
    channel.close()
    return
  }
  // Fallback cho trình duyệt cũ không hỗ trợ BroadcastChannel (chỉ gửi tín hiệu, không lưu token/user).
  try {
    window.localStorage.setItem(AUTH_STORAGE_EVENT_KEY, JSON.stringify(message))
    window.localStorage.removeItem(AUTH_STORAGE_EVENT_KEY)
  } catch {
    // Bỏ qua nếu môi trường chặn localStorage.
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading' })
  const currentUsernameRef = useRef<string | null>(null)
  const lastExpiredUsernameRef = useRef<string | null>(null)
  const [canRestorePathAfterLogin, setCanRestorePathAfterLogin] = useState(false)

  const clearSessionState = useCallback((notice: SessionNotice, rememberUsernameForRestore: boolean) => {
    lastExpiredUsernameRef.current = rememberUsernameForRestore ? currentUsernameRef.current : null
    currentUsernameRef.current = null
    setCanRestorePathAfterLogin(false)
    clearAllLookups()
    setAccessToken(null)
    setState({ status: 'anonymous', notice })
  }, [])

  useEffect(() => {
    let active = true
    setSessionExpiredHandler(() => {
      if (!active) return
      clearSessionState('sessionExpired', true)
    })
    setRefreshHandler((data) => {
      const prevUsername = currentUsernameRef.current
      if (prevUsername !== null && prevUsername !== data.user.username) {
        if (active) clearSessionState('accountSwitched', false)
        return false
      }
      currentUsernameRef.current = data.user.username
      if (active) {
        setState({ status: 'authenticated', user: data.user })
      }
      return true
    })

    const handleSync = (message: AuthSyncMessage) => {
      if (!active) return
      if (message.type === 'logout') {
        if (currentUsernameRef.current !== null) {
          clearSessionState('loggedOut', false)
        }
        return
      }
      if (message.type === 'login') {
        if (currentUsernameRef.current !== null && currentUsernameRef.current !== message.username) {
          clearSessionState('accountSwitched', false)
        } else if (currentUsernameRef.current === null) {
          clearAllLookups()
        }
      }
    }

    const channel = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel(AUTH_CHANNEL_NAME) : null
    if (channel) {
      channel.onmessage = (event: MessageEvent<AuthSyncMessage>) => {
        if (event.data) handleSync(event.data)
      }
    }
    const onStorage = (event: StorageEvent) => {
      if (event.key !== AUTH_STORAGE_EVENT_KEY || !event.newValue) return
      try {
        handleSync(JSON.parse(event.newValue) as AuthSyncMessage)
      } catch {
        // Bỏ qua payload lỗi.
      }
    }
    window.addEventListener('storage', onStorage)

    // Khôi phục phiên sau khi tải lại trang. StrictMode gọi effect hai lần, nhưng refreshSession
    // gộp các lần gọi đồng thời nên chỉ có một request refresh được gửi.
    void refreshSession().then((data) => {
      if (!active) return
      if (data) {
        currentUsernameRef.current = data.user.username
        setState({ status: 'authenticated', user: data.user })
      } else {
        currentUsernameRef.current = null
        setState({ status: 'anonymous' })
      }
    })
    return () => {
      active = false
      setSessionExpiredHandler(null)
      setRefreshHandler(null)
      channel?.close()
      window.removeEventListener('storage', onStorage)
    }
  }, [clearSessionState])

  const login = useCallback(async (username: string, password: string) => {
    clearAllLookups()
    const data = await apiLogin(username, password)
    const sameExpiredUser =
      lastExpiredUsernameRef.current !== null && lastExpiredUsernameRef.current === data.user.username
    lastExpiredUsernameRef.current = null
    currentUsernameRef.current = data.user.username
    setCanRestorePathAfterLogin(sameExpiredUser)
    broadcastAuthEvent({ type: 'login', username: data.user.username, at: Date.now() })
    setState({ status: 'authenticated', user: data.user })
  }, [])

  const logout = useCallback(async () => {
    let failed = false
    try {
      await apiLogout()
    } catch {
      failed = true
    } finally {
      clearSessionState(failed ? 'logoutFailed' : 'loggedOut', false)
      broadcastAuthEvent({ type: 'logout', at: Date.now() })
    }
  }, [clearSessionState])

  const endSession = useCallback(
    (notice: SessionNotice) => {
      clearSessionState(notice, false)
      broadcastAuthEvent({ type: 'logout', at: Date.now() })
    },
    [clearSessionState],
  )

  const value = useMemo(
    () => ({ state, login, logout, endSession, canRestorePathAfterLogin }),
    [state, login, logout, endSession, canRestorePathAfterLogin],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

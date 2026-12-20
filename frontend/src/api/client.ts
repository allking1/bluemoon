// Gọi API backend qua đường dẫn tương đối /api/v1. Khi dev, Vite proxy chuyển tới backend trong container.
//
// Token:
// - Access token chỉ giữ trong bộ nhớ, không ghi localStorage/sessionStorage.
// - Refresh token nằm trong cookie HttpOnly do backend đặt; script trên trang không đọc được.
import type { AuthResponse } from './auth'

const API_BASE = '/api/v1'

// Endpoint công khai: 401 ở đây là kết quả nghiệp vụ (sai mật khẩu, token hết hạn), không phải dấu hiệu cần refresh.
const NO_REFRESH_PATHS = new Set(['/auth/login', '/auth/register', '/auth/refresh', '/auth/logout'])

export type ProblemBody = {
  status?: number
  title?: string
  detail?: string
  code?: string
  errorCode?: string
  errors?: Record<string, string>
}

export class ApiError extends Error {
  readonly status: number
  /** Mã lỗi nghiệp vụ. Backend đang trả cả errorCode và code trong thời gian chuyển đổi (docs/api/property.md). */
  readonly key: string | null
  /** Dùng để phân biệt lỗi đăng nhập vốn không có code (Account Locked, Account Disabled). */
  readonly title: string | null
  readonly fieldErrors: Readonly<Record<string, string>>

  constructor(status: number, body: ProblemBody | null) {
    super(`API error ${status}${body?.title ? `: ${body.title}` : ''}`)
    this.name = 'ApiError'
    this.status = status // 0 = không kết nối được máy chủ
    this.key = body?.errorCode ?? body?.code ?? null
    this.title = body?.title ?? null
    this.fieldErrors = body?.errors ?? {}
  }
}

let accessToken: string | null = null
let authEpoch = 0
let refreshInFlight: Promise<AuthResponse | null> | null = null
let sessionExpiredHandler: (() => void) | null = null
let refreshHandler: ((data: AuthResponse) => boolean) | null = null

export function setAccessToken(token: string | null) {
  if (token !== accessToken) {
    authEpoch += 1
  }
  accessToken = token
}

export function setSessionExpiredHandler(handler: (() => void) | null) {
  sessionExpiredHandler = handler
}

/**
 * Callback khi refresh token thành công. Trả `false` để từ chối token mới (ví dụ phát hiện cookie
 * đã bị tab khác đổi sang tài khoản khác) và hủy mọi retry tự động.
 */
export function setRefreshHandler(handler: ((data: AuthResponse) => boolean) | null) {
  refreshHandler = handler
}

/**
 * Xin access token mới bằng cookie refresh_token. Trả null nếu phiên không còn.
 *
 * Backend có reuse detection: nếu một refresh token bị dùng hai lần, toàn bộ phiên bị thu hồi.
 * Vì vậy mọi lần refresh phải chạy tuần tự: trong một tab thì gộp chung một promise,
 * giữa các tab thì dùng Web Locks. Tab chờ khóa sẽ gửi cookie mới mà tab trước vừa nhận.
 */
export function refreshSession(): Promise<AuthResponse | null> {
  refreshInFlight ??= withRefreshLock().finally(() => {
    refreshInFlight = null
  })
  return refreshInFlight
}

function withRefreshLock(): Promise<AuthResponse | null> {
  if ('locks' in navigator) {
    return navigator.locks.request('bluemoon-refresh-token', () => requestRefresh())
  }
  return requestRefresh()
}

async function requestRefresh(): Promise<AuthResponse | null> {
  const epochBefore = authEpoch
  try {
    const res = await fetch(`${API_BASE}/auth/refresh`, {
      method: 'POST',
      credentials: 'same-origin',
      headers: { Accept: 'application/json' },
    })
    if (epochBefore !== authEpoch) return null
    if (!res.ok) {
      accessToken = null
      return null
    }
    const data = (await res.json()) as AuthResponse
    if (epochBefore !== authEpoch) return null
    if (refreshHandler && !refreshHandler(data)) {
      accessToken = null
      authEpoch += 1
      return null
    }
    accessToken = data.accessToken
    return data
  } catch {
    return null
  }
}

export type RequestOptions = Omit<RequestInit, 'body'> & { json?: unknown }

export function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return send(path, options, 'application/json', !NO_REFRESH_PATHS.has(path)).then(async (res) => {
    const text = await res.text()
    return (text ? JSON.parse(text) : undefined) as T
  })
}

export type DownloadedFile = { blob: Blob; filename: string | null }

/** Tải file nhị phân (ví dụ .xlsx). Lỗi vẫn đọc theo ProblemDetail như apiRequest. */
export async function apiDownload(path: string, accept: string): Promise<DownloadedFile> {
  const res = await send(path, {}, `${accept}, application/problem+json`, true)
  return { blob: await res.blob(), filename: filenameFrom(res.headers.get('Content-Disposition')) }
}

async function send(path: string, options: RequestOptions, accept: string, allowRefresh: boolean): Promise<Response> {
  const { json, headers: extraHeaders, ...init } = options
  const headers = new Headers(extraHeaders)
  headers.set('Accept', accept)
  if (json !== undefined) headers.set('Content-Type', 'application/json')
  const epochUsed = authEpoch
  const tokenUsed = accessToken
  if (tokenUsed) headers.set('Authorization', `Bearer ${tokenUsed}`)

  let res: Response
  try {
    res = await fetch(`${API_BASE}${path}`, {
      ...init,
      headers,
      credentials: 'same-origin',
      // Dữ liệu phụ thuộc người đăng nhập và thay đổi liên tục: không dùng lại phản hồi cũ từ cache trình duyệt.
      cache: 'no-store',
      body: json === undefined ? undefined : JSON.stringify(json),
    })
  } catch {
    throw new ApiError(0, null)
  }

  if (res.status === 401 && allowRefresh) {
    // Nếu phiên đã đổi (logout/login tài khoản khác) trong lúc request đang chạy, tuyệt đối không retry bằng token mới.
    if (epochUsed !== authEpoch) {
      // Chỉ retry khi cùng một phiên được refresh (không do logout/switch user).
      throw new ApiError(res.status, await readProblem(res))
    }
    if (await refreshSession()) return send(path, options, accept, false)
    if (epochUsed === authEpoch) {
      sessionExpiredHandler?.()
    }
  }

  if (!res.ok) throw new ApiError(res.status, await readProblem(res))
  return res
}

// Ưu tiên filename* (RFC 5987, UTF-8) rồi mới tới filename thường.
function filenameFrom(header: string | null): string | null {
  if (!header) return null
  const encoded = /filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/.exec(header)
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1].trim())
    } catch {
      // Rơi xuống filename thường.
    }
  }
  const plain = /filename\s*=\s*"?([^";]+)"?/.exec(header)
  return plain ? plain[1].trim() : null
}

async function readProblem(res: Response): Promise<ProblemBody | null> {
  try {
    return (await res.json()) as ProblemBody
  } catch {
    return null
  }
}

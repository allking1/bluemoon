// Đổi tài khoản trên cùng một máy (demo): không để dữ liệu của người trước sót lại.
// - Đăng xuất: tải lại hẳn trang về màn đăng nhập để xóa mọi trạng thái trong bộ nhớ.
// - Đăng nhập/đăng xuất ở một tab: báo các tab khác tải lại, vì mọi tab dùng chung cookie refresh.
import type { SessionNotice } from '../auth/context'

const CHANNEL = 'bluemoon-session'
const NOTICE_KEY = 'bluemoon.sessionNotice'
const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel(CHANNEL)

/** Báo các tab khác rằng phiên đã đổi (đăng nhập tài khoản khác hoặc đăng xuất). */
export function announceSessionChange() {
  channel?.postMessage('changed')
}

/** Tab khác đổi phiên: tải lại về trang tổng quan của tài khoản hiện tại (hoặc màn đăng nhập). */
export function onSessionChangedElsewhere(reload: () => void): () => void {
  if (!channel) return () => {}
  const listener = () => reload()
  channel.addEventListener('message', listener)
  return () => channel.removeEventListener('message', listener)
}

/** Giữ lý do kết thúc phiên qua lần tải lại trang để màn đăng nhập vẫn hiện thông báo. */
export function rememberNotice(notice: SessionNotice) {
  try {
    window.sessionStorage.setItem(NOTICE_KEY, notice)
  } catch {
    // Không lưu được thì chỉ mất dòng thông báo.
  }
}

export function takeNotice(): SessionNotice | undefined {
  try {
    const notice = window.sessionStorage.getItem(NOTICE_KEY) as SessionNotice | null
    window.sessionStorage.removeItem(NOTICE_KEY)
    return notice ?? undefined
  } catch {
    return undefined
  }
}

/** Tải lại hẳn trang: xóa bộ nhớ đệm, dữ liệu đã tải và trạng thái giao diện của phiên cũ. */
export function hardReload(path: string) {
  window.location.replace(path)
}

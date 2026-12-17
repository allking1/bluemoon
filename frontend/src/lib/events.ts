// Sự kiện trong ứng dụng cho những chỗ cần cập nhật khi màn hình khác thay đổi dữ liệu.
const VERIFICATIONS_CHANGED = 'bluemoon:verifications-changed'

/** Báo rằng danh sách đơn xác minh đã đổi (vd sau khi duyệt/từ chối), để badge trên menu tải lại. */
export function notifyVerificationsChanged() {
  window.dispatchEvent(new Event(VERIFICATIONS_CHANGED))
}

export function onVerificationsChanged(listener: () => void): () => void {
  window.addEventListener(VERIFICATIONS_CHANGED, listener)
  return () => window.removeEventListener(VERIFICATIONS_CHANGED, listener)
}

const NOTIFICATIONS_CHANGED = 'bluemoon:notifications-changed'

/** Báo rằng hộp thư thông báo đã đổi (đánh dấu đã đọc, vừa phát hành), để số chưa đọc trên header tải lại. */
export function notifyNotificationsChanged() {
  window.dispatchEvent(new Event(NOTIFICATIONS_CHANGED))
}

export function onNotificationsChanged(listener: () => void): () => void {
  window.addEventListener(NOTIFICATIONS_CHANGED, listener)
  return () => window.removeEventListener(NOTIFICATIONS_CHANGED, listener)
}

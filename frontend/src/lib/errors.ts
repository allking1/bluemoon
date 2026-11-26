// Đổi lỗi API thành câu hiển thị theo ngôn ngữ đang chọn (DESIGN.md mục 8).
// Không bao giờ hiển thị `detail` của backend: quy ước nhóm để detail bằng tiếng Anh, và có lúc
// nó không đúng ngữ cảnh (vd refresh bằng token đã dùng trả "sai mật khẩu").
import { ApiError } from '../api/client'
import i18n from '../i18n'

export function errorMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return i18n.t('error.http.unknown')
  if (error.status === 0) return i18n.t('error.http.network')
  if (error.key && i18n.exists(`error.${error.key}`)) return i18n.t(`error.${error.key}`)
  const status = error.status >= 500 ? '500' : String(error.status)
  return i18n.exists(`error.http.${status}`) ? i18n.t(`error.http.${status}`) : i18n.t('error.http.unknown')
}

/** Lỗi đăng nhập không có `code`; backend phân biệt bằng `title` (GlobalExceptionHandler). */
export function loginErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.title === 'Account Locked') return i18n.t('auth.login.locked')
    if (error.title === 'Account Disabled') return i18n.t('auth.login.disabled')
    if (error.status === 401) return i18n.t('auth.login.badCredentials')
  }
  return errorMessage(error)
}

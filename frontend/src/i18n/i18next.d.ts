// Bật kiểm tra khóa dịch lúc biên dịch: t('khóa.không.tồn.tại') sẽ báo lỗi khi build.
import 'i18next'
import type vi from './locales/vi'

declare module 'i18next' {
  interface CustomTypeOptions {
    defaultNS: 'translation'
    resources: { translation: typeof vi }
  }
}

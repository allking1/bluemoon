import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import en from './locales/en'
import vi from './locales/vi'

export const SUPPORTED_LANGUAGES = ['vi', 'en'] as const
export type Language = (typeof SUPPORTED_LANGUAGES)[number]

// Tên ngôn ngữ luôn viết bằng chính ngôn ngữ đó, không dịch theo ngôn ngữ đang chọn.
export const LANGUAGE_NAMES: Record<Language, string> = { vi: 'Tiếng Việt', en: 'English' }

// Locale dùng cho Intl. Tiếng Anh dùng en-GB để giữ thứ tự ngày/tháng/năm, tránh nhầm với kiểu Mỹ.
const LOCALES: Record<Language, string> = { vi: 'vi-VN', en: 'en-GB' }

export function localeOf(language: string): string {
  return isLanguage(language) ? LOCALES[language] : LOCALES.vi
}

const STORAGE_KEY = 'bluemoon.language'

function isLanguage(value: string | null): value is Language {
  return value !== null && (SUPPORTED_LANGUAGES as readonly string[]).includes(value)
}

// Chưa chọn thì dùng vi; không tự đoán theo ngôn ngữ trình duyệt (DESIGN.md mục 12).
function initialLanguage(): Language {
  const saved = localStorage.getItem(STORAGE_KEY)
  return isLanguage(saved) ? saved : 'vi'
}

void i18n.use(initReactI18next).init({
  resources: { vi: { translation: vi }, en: { translation: en } },
  lng: initialLanguage(),
  fallbackLng: 'vi',
  interpolation: { escapeValue: false }, // React đã tự escape khi render
  react: { useSuspense: false }, // tài nguyên nạp sẵn, không cần Suspense
})

document.documentElement.lang = i18n.language
i18n.on('languageChanged', (language) => {
  document.documentElement.lang = language
  if (isLanguage(language)) localStorage.setItem(STORAGE_KEY, language)
})

export function changeLanguage(language: Language) {
  return i18n.changeLanguage(language)
}

export default i18n

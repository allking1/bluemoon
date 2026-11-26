import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'

/** Đặt <title> theo khóa dịch; tự đổi khi đổi ngôn ngữ. */
export function usePageTitle(titleKey: string) {
  const { t } = useTranslation()
  const title = t(titleKey)
  const appName = t('common.appName')
  useEffect(() => {
    document.title = `${title} · ${appName}`
  }, [title, appName])
}

import { useTranslation } from 'react-i18next'

export function FullPageLoading() {
  const { t } = useTranslation()
  return (
    <div className="bm-loading" role="status" aria-live="polite">
      {t('common.loading')}
    </div>
  )
}

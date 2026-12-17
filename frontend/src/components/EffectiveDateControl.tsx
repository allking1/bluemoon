import { useTranslation } from 'react-i18next'
import { firstDayOfMonthIso, todayIso } from '../lib/dates'
import { DateField } from './form'

/**
 * Chọn "xem tại ngày" cho dữ liệu có hiệu lực theo ngày. Rỗng = toàn bộ lịch sử.
 * Nút "Ngày 01 tháng này" vì người chịu phí của kỳ tháng được chốt tại ngày 01 (L-04).
 */
export function EffectiveDateControl({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const { t } = useTranslation()
  const today = todayIso()
  return (
    <div className="bm-filters">
      <DateField label={t('period.viewAt')} value={value} onChange={onChange} hint={t('period.viewAtHint')} />
      <div className="bm-row">
        <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => onChange('')}>
          {t('period.allHistory')}
        </button>
        <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => onChange(today)}>
          {t('period.today')}
        </button>
        <button
          type="button"
          className="bm-btn bm-btn--secondary bm-btn--small"
          onClick={() => onChange(firstDayOfMonthIso(today))}
        >
          {t('period.firstOfMonth')}
        </button>
      </div>
    </div>
  )
}

import { useTranslation } from 'react-i18next'
import { CloseTinyIcon } from './icons'

export type FilterChip = {
  id: string
  label: string
  onRemove: () => void
}

/** Thanh chip mảnh nằm ngay trên bảng, chỉ hiện khi đang có bộ lọc hoặc sắp xếp. */
export function ActiveFilterBar({ chips, onClearAll }: { chips: readonly FilterChip[]; onClearAll?: () => void }) {
  const { t } = useTranslation()
  if (chips.length === 0) return null
  return (
    <div className="bm-active-filters" role="region" aria-label={t('table.clearAll')}>
      {chips.map((chip) => (
        <span key={chip.id} className="bm-active-chip">
          <span>{chip.label}</span>
          <button
            type="button"
            className="bm-active-chip__remove"
            aria-label={`${t('table.clearColumn')} ${chip.label}`}
            onClick={chip.onRemove}
          >
            <CloseTinyIcon size={11} />
          </button>
        </span>
      ))}
      {onClearAll && chips.length > 1 && (
        <button type="button" className="bm-active-filters__clear" onClick={onClearAll}>
          {t('table.clearAll')}
        </button>
      )}
    </div>
  )
}

import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { errorMessage } from '../lib/errors'
import { FieldShell } from './form'

type Props<T> = {
  label: string
  hint?: ReactNode
  error?: string | null
  placeholder?: string
  selected: T | null
  onSelect: (item: T | null) => void
  search: (query: string) => Promise<T[]>
  getKey: (item: T) => number
  renderItem: (item: T) => ReactNode
  /** Gợi ý sẵn nội dung tìm kiếm, vd họ tên tự khai trong đơn xác minh. */
  initialQuery?: string
  /** Hành động phụ hiện dưới ô tìm khi chưa chọn, vd "Tạo hồ sơ mới" để không bị kẹt khi không tìm thấy. */
  extraAction?: ReactNode
}

/**
 * Chọn một đối tượng có sẵn (người, căn) bằng tìm kiếm, thay vì bắt người dùng gõ ID.
 * Nhấn Enter trong ô tìm kiếm sẽ tìm, không gửi form chứa nó.
 */
export function EntityPicker<T>({
  label,
  hint,
  error,
  placeholder,
  selected,
  onSelect,
  search,
  getKey,
  renderItem,
  initialQuery = '',
  extraAction,
}: Props<T>) {
  const { t } = useTranslation()
  const [query, setQuery] = useState(initialQuery)
  const [results, setResults] = useState<T[] | null>(null)
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState<unknown>(null)

  async function runSearch() {
    const text = query.trim()
    if (!text) return
    setBusy(true)
    setFailure(null)
    try {
      setResults(await search(text))
    } catch (problem) {
      setFailure(problem)
      setResults(null)
    } finally {
      setBusy(false)
    }
  }

  return (
    <FieldShell label={label} hint={hint} error={error}>
      {({ id, describedBy, invalid }) =>
        selected ? (
          <div className="bm-picker__selected">
            <div>{renderItem(selected)}</div>
            <button
              id={id}
              type="button"
              className="bm-btn bm-btn--link"
              aria-describedby={describedBy}
              onClick={() => {
                onSelect(null)
                setResults(null)
              }}
            >
              {t('picker.change')}
            </button>
          </div>
        ) : (
          <div className="bm-picker">
            <div className="bm-picker__search">
              <input
                id={id}
                className="bm-input"
                type="search"
                value={query}
                placeholder={placeholder}
                onChange={(event) => setQuery(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault()
                    void runSearch()
                  }
                }}
                aria-invalid={invalid || undefined}
                aria-describedby={describedBy}
              />
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => void runSearch()} disabled={busy}>
                {busy ? t('picker.searching') : t('picker.search')}
              </button>
            </div>
            {failure !== null && <p className="bm-field-error">{errorMessage(failure)}</p>}
            {results !== null &&
              (results.length === 0 ? (
                <p className="bm-hint" role="status">
                  {t('picker.noResults')}
                </p>
              ) : (
                <ul className="bm-picker__results" aria-label={t('picker.results')}>
                  {results.map((item) => (
                    <li key={getKey(item)}>
                      <button type="button" className="bm-picker__option" onClick={() => onSelect(item)}>
                        {renderItem(item)}
                      </button>
                    </li>
                  ))}
                </ul>
              ))}
            {extraAction}
          </div>
        )
      }
    </FieldShell>
  )
}

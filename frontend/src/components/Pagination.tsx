import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import type { Paged } from '../api/page'
import { formatCount } from '../lib/format'
import { PAGE_SIZE_OPTIONS, setPageSize } from '../lib/pageSize'

/**
 * Thanh phân trang và ô chọn số dòng mỗi trang (5/10/20/50, lựa chọn chung cho mọi danh sách).
 * Đổi số dòng thì về trang đầu. Danh sách không quá 5 dòng thì không hiện gì.
 */
export function Pagination<T>({ data, onPage }: { data: Paged<T>; onPage: (page: number) => void }) {
  const { t } = useTranslation()
  const sizeId = useId()
  if (data.totalElements <= PAGE_SIZE_OPTIONS[0]) return null
  const pageNumber = data.page + 1
  const totalPages = Math.max(data.totalPages, 1)
  return (
    <nav className="bm-pagination" aria-label={t('pagination.label')}>
      <span className="bm-row" style={{ gap: 8 }}>
        <label htmlFor={sizeId}>{t('pagination.pageSize')}</label>
        <select
          id={sizeId}
          className="bm-select bm-pagination__size"
          value={data.size}
          onChange={(event) => {
            setPageSize(Number(event.target.value))
            onPage(0)
          }}
        >
          {PAGE_SIZE_OPTIONS.map((size) => (
            <option key={size} value={size}>
              {size}
            </option>
          ))}
        </select>
        <span>{t('pagination.summary', { page: pageNumber, totalPages, total: formatCount(data.totalElements) })}</span>
      </span>
      {totalPages > 1 && (
        <span className="bm-row">
          <button type="button" className="bm-btn bm-btn--link" disabled={data.page <= 0} onClick={() => onPage(data.page - 1)}>
            ‹ {t('pagination.previous')}
          </button>
          <button
            type="button"
            className="bm-btn bm-btn--link"
            disabled={pageNumber >= totalPages}
            onClick={() => onPage(data.page + 1)}
          >
            {t('pagination.next')} ›
          </button>
        </span>
      )}
    </nav>
  )
}

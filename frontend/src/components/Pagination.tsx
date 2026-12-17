import { useTranslation } from 'react-i18next'
import type { Paged } from '../api/page'
import { formatCount } from '../lib/format'

export function Pagination<T>({ data, onPage }: { data: Paged<T>; onPage: (page: number) => void }) {
  const { t } = useTranslation()
  // Chỉ một trang thì không cần điều hướng; tổng số đã có ở caption của bảng.
  if (data.totalPages <= 1) return null
  const pageNumber = data.page + 1
  const totalPages = Math.max(data.totalPages, 1)
  return (
    <nav className="bm-pagination" aria-label={t('pagination.label')}>
      <span>
        {t('pagination.summary', { page: pageNumber, totalPages, total: formatCount(data.totalElements) })}
      </span>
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
    </nav>
  )
}

import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { errorMessage } from '../lib/errors'
import type { QueryState } from '../lib/useQuery'
import { Alert } from './Alert'

/** Khung xương giữ bố cục trong lúc tải lần đầu (DESIGN.md 7.7). */
export function LoadingRows({ rows = 4 }: { rows?: number }) {
  const { t } = useTranslation()
  return (
    <div className="bm-skeleton" role="status" aria-live="polite">
      <span className="sr-only">{t('common.loading')}</span>
      {Array.from({ length: rows }, (_, index) => (
        <span key={index} style={{ width: `${90 - index * 12}%` }} />
      ))}
    </div>
  )
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="bm-card__body bm-stack">
      <Alert tone="danger">{errorMessage(error)}</Alert>
      {onRetry && (
        <div>
          <button type="button" className="bm-btn bm-btn--secondary" onClick={onRetry}>
            {t('common.retry')}
          </button>
        </div>
      )}
    </div>
  )
}

export function EmptyState({ children }: { children: ReactNode }) {
  return <p className="bm-empty">{children}</p>
}

/** Hiển thị đang tải / lỗi / rỗng cho một truy vấn, rồi mới tới nội dung. */
export function QueryContent<T>({
  query,
  isEmpty,
  empty,
  children,
}: {
  query: QueryState<T>
  isEmpty?: (data: T) => boolean
  empty?: ReactNode
  children: (data: T) => ReactNode
}) {
  const { t } = useTranslation()
  if (query.data === undefined) {
    if (query.error) return <ErrorState error={query.error} onRetry={query.reload} />
    return <LoadingRows />
  }
  const emptyResult = Boolean(isEmpty?.(query.data) && empty)
  const emptyPage = emptyResult && query.hasMorePagesWhenEmpty
  return (
    <>
      {query.error !== null && <ErrorState error={query.error} onRetry={query.reload} />}
      {emptyPage && <EmptyState>{t('table.emptyPage')}</EmptyState>}
      {emptyResult && !emptyPage ? <EmptyState>{empty}</EmptyState> : children(query.data)}
    </>
  )
}

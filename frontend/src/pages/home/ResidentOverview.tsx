import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { searchInvoices } from '../../api/billing'
import { myNotifications } from '../../api/notification'
import { fetchAllPages } from '../../api/page'
import { Alert } from '../../components/Alert'
import { LoadingRows } from '../../components/QueryStates'
import { todayIso } from '../../lib/dates'
import { formatDate, formatDateTime } from '../../lib/format'
import { formatVnd, sumWholeVnd } from '../../lib/money'
import { compareDate, comparePriority } from '../../lib/tableSort'
import { useQuery } from '../../lib/useQuery'
import { CategoryTag } from '../notifications/CategoryTag'
import { PriorityBadge } from '../notifications/PriorityBadge'

const LATEST_NOTIFICATIONS = 3
const OVERVIEW_FETCH_SIZE = 20

/**
 * Tổng quan cho cư dân, chỉ dùng API USER được gọi: hóa đơn của chính mình (L-07) và hộp thư.
 * Đóng góp, khoản thu, hộ và căn chưa có API cho USER (docs/domain.md O-01), nên chưa hiển thị ở đây.
 */
export function ResidentOverview({ linked }: { linked: boolean }) {
  const { t } = useTranslation()
  const debt = useQuery(async () => {
    if (!linked) return null
    // Chỉ hóa đơn đã phát hành mới là nghĩa vụ phải đóng; hóa đơn đã hủy không tính.
    const all = await fetchAllPages((page, size) => searchInvoices({ status: 'ISSUED', page, size }))
    const owing = all.items.filter((invoice) => invoice.remainingAmount > 0)
    const today = todayIso()
    const dueDates = owing.map((invoice) => invoice.dueDate).sort()
    return {
      total: Number(sumWholeVnd(owing.map((invoice) => String(invoice.remainingAmount)))),
      count: owing.length,
      overdue: owing.filter((invoice) => invoice.dueDate < today).length,
      // Hạn sắp tới gần nhất; nếu chỉ còn hóa đơn đã quá hạn thì hiện hạn quá lâu nhất.
      nextDue: dueDates.find((date) => date >= today) ?? dueDates[0] ?? null,
      complete: all.complete,
    }
  }, [linked])
  const latest = useQuery(async () => {
    const res = await myNotifications({ page: 0, size: OVERVIEW_FETCH_SIZE })
    const sorted = res.items.slice().sort((a, b) => {
      const byPriority = comparePriority(b.priority, a.priority)
      if (byPriority !== 0) return byPriority
      return compareDate(b.deliveredAt, a.deliveredAt)
    })
    return { ...res, items: sorted.slice(0, LATEST_NOTIFICATIONS) }
  }, [])

  return (
    <div className="bm-stack" style={{ gap: 16 }}>
      {!linked && <Alert tone="info">{t('myInvoices.noPerson')}</Alert>}
      {linked && (
        <section aria-labelledby="resident-debt">
          <h2 id="resident-debt" className="bm-card__title" style={{ marginBottom: 10 }}>
            {t('home.resident.debtTitle')}
          </h2>
          {debt.error ? (
            <Alert tone="danger">{t('home.resident.loadFailed')}</Alert>
          ) : debt.data === undefined ? (
            <LoadingRows />
          ) : debt.data === null ? null : (
            <div className="bm-stack" style={{ gap: 12 }}>
              {debt.data.overdue > 0 && <Alert tone="warning">{t('home.resident.overdue', { count: debt.data.overdue })}</Alert>}
              <div className="bm-stats">
                <Link to="/my-invoices" className="bm-card bm-stat">
                  <span className="bm-muted">{t('home.resident.remaining')}</span>
                  <span className="bm-stat__value">{formatVnd(debt.data.total)}</span>
                </Link>
                <Link to="/my-invoices" className="bm-card bm-stat">
                  <span className="bm-muted">{t('home.resident.owingCount')}</span>
                  <span className="bm-stat__value">{debt.data.count}</span>
                </Link>
                <Link to="/my-invoices" className="bm-card bm-stat">
                  <span className="bm-muted">{t('home.resident.nextDue')}</span>
                  <span className="bm-stat__value">{debt.data.nextDue ? formatDate(debt.data.nextDue) : '—'}</span>
                </Link>
              </div>
              {!debt.data.complete && <p className="bm-hint">{t('home.resident.partial')}</p>}
            </div>
          )}
        </section>
      )}
      <section className="bm-card" style={{ padding: 20 }} aria-labelledby="resident-news">
        <div className="bm-row" style={{ justifyContent: 'space-between', marginBottom: 8 }}>
          <h2 id="resident-news" className="bm-card__title" style={{ margin: 0 }}>
            {t('home.resident.latestTitle')}
          </h2>
          <Link to="/notifications">{t('home.resident.allNotifications')}</Link>
        </div>
        {latest.error ? (
          <Alert tone="danger">{t('home.resident.loadFailed')}</Alert>
        ) : latest.data === undefined ? (
          <LoadingRows />
        ) : latest.data.items.length === 0 ? (
          <p className="bm-muted">{t('inbox.empty')}</p>
        ) : (
          <ul className="bm-inbox">
            {latest.data.items.map((item) => (
              <li key={item.recipientId} className={`bm-inbox__item${item.read ? ' bm-inbox__item--read' : ''}`}>
                <div className="bm-row" style={{ gap: 8 }}>
                  <span className="bm-inbox__title">{item.title}</span>
                  <PriorityBadge priority={item.priority} />
                  <CategoryTag category={item.category} />
                  {!item.read && <span className="sr-only">{t('inbox.unreadMarker')}</span>}
                </div>
                <span className="bm-hint">
                  {formatDateTime(item.deliveredAt)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { markAllNotificationsRead, markNotificationRead, myNotifications, NOTIFICATION_CATEGORIES, type MyNotification, type NotificationCategory } from '../../api/notification'
import { Alert } from '../../components/Alert'
import { SelectField } from '../../components/form'
import { CheckBoxCheckedIcon, CheckBoxIcon } from '../../components/icons'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { errorMessage } from '../../lib/errors'
import { notifyNotificationsChanged } from '../../lib/events'
import { formatDateTime } from '../../lib/format'
import { compareDate, comparePriority, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { PriorityBadge } from './PriorityBadge'

type Filter = 'all' | 'unread'

const INBOX_SORT: SortState = { key: 'priorityTime', dir: 'desc' }
const INBOX_COMPARATORS = {
  priorityTime: (a: MyNotification, b: MyNotification) => {
    const byPriority = comparePriority(a.priority, b.priority)
    if (byPriority !== 0) return byPriority
    return compareDate(a.deliveredAt, b.deliveredAt)
  },
}

/** Hộp thư thông báo của tài khoản đang đăng nhập (BM-022a): ưu tiên Khẩn → Quan trọng → Thường, mới nhất ở trên. */
export function InboxPage() {
  const { t } = useTranslation()
  usePageTitle('nav.notifications')
  const [filter, setFilter] = useState<Filter>('all')
  const [category, setCategory] = useState<NotificationCategory | ''>('')
  const [page, setPage] = useState(0)
  const [failure, setFailure] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const notifications = useHybridPagedTable<MyNotification>({
    fetchPage: (p, size) => myNotifications({ unreadOnly: filter === 'unread' ? true : null, category, page: p, size }),
    deps: [filter, category],
    page,
    sort: INBOX_SORT,
    comparators: INBOX_COMPARATORS,
  })

  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setFailure(null)
    try {
      await action()
      notifications.reload()
      notifyNotificationsChanged()
    } catch (error) {
      setFailure(error)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div>
      <PageHeader
        title={t('nav.notifications')}
        description={t('inbox.description')}
        actions={
          <button type="button" className="bm-btn bm-btn--secondary" disabled={busy} onClick={() => void run(markAllNotificationsRead)}>
            {t('inbox.markAllRead')}
          </button>
        }
      />
      {failure !== null && <Alert tone="danger">{errorMessage(failure)}</Alert>}
      <section className="bm-card">
        <div className="bm-card__body" style={{ paddingBottom: 0 }}>
          <Tabs<Filter>
            tabs={[
              { id: 'all', label: t('inbox.all') },
              { id: 'unread', label: t('inbox.unread') },
            ]}
            active={filter}
            onChange={(value) => {
              setFilter(value)
              setPage(0)
            }}
            label={t('inbox.filterLabel')}
            idPrefix="inbox"
          />
        </div>
        <TabPanel id={filter} idPrefix="inbox">
          <div className="bm-filters">
            <SelectField<NotificationCategory>
              label={t('notifications.category')}
              value={category}
              onChange={(value) => {
                setCategory(value)
                setPage(0)
              }}
              options={NOTIFICATION_CATEGORIES.map((value) => ({ value, label: t(`enum.NotificationCategory.${value}`) }))}
              placeholder={t('form.all')}
            />
          </div>
          <QueryContent query={notifications} isEmpty={(data) => data.items.length === 0} empty={filter === 'unread' ? t('inbox.emptyUnread') : t('inbox.empty')}>
            {(data) => (
              <>
                <ul className="bm-inbox" aria-label={t('nav.notifications')}>
                  {data.items.map((item) => (
                    <InboxItem key={item.recipientId} item={item} disabled={busy} onRead={() => void run(() => markNotificationRead(item.recipientId))} />
                  ))}
                </ul>
                <Pagination data={data} onPage={setPage} />
              </>
            )}
          </QueryContent>
        </TabPanel>
      </section>
    </div>
  )
}

function InboxItem({ item, disabled, onRead }: { item: MyNotification; disabled: boolean; onRead: () => void }) {
  const { t } = useTranslation()
  return (
    <li>
      <article className={`bm-inbox__item${item.read ? ' bm-inbox__item--read' : ''}`}>
        <div className="bm-inbox__body">
          <div className="bm-row">
            <h2 className="bm-inbox__title" style={{ fontSize: 16 }}>
              {item.title}
            </h2>
            <PriorityBadge priority={item.priority} />
            {!item.read && <span className="sr-only">{t('inbox.unreadMarker')}</span>}
          </div>
          <p className="bm-inbox__content">{item.content}</p>
          <p className="bm-hint">
            {t(`enum.NotificationCategory.${item.category}`)} · {formatDateTime(item.deliveredAt)}
            {item.sourceType === 'SYSTEM' && <> · {t('inbox.system')}</>}
          </p>
        </div>
        {item.read ? (
          <span className="bm-inbox__check bm-inbox__check--done" aria-hidden="true">
            <CheckBoxCheckedIcon size={20} />
          </span>
        ) : (
          <button
            type="button"
            className="bm-inbox__check"
            disabled={disabled}
            onClick={onRead}
            aria-label={`${t('inbox.markRead')}: ${item.title}`}
            title={t('inbox.markRead')}
          >
            <CheckBoxIcon size={20} />
          </button>
        )}
      </article>
    </li>
  )
}

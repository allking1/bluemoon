import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { markAllNotificationsRead, markNotificationRead, myNotifications, NOTIFICATION_CATEGORIES, type MyNotification, type NotificationCategory } from '../../api/notification'
import { Alert } from '../../components/Alert'
import { SelectField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { errorMessage } from '../../lib/errors'
import { notifyNotificationsChanged } from '../../lib/events'
import { formatDateTime } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { PriorityBadge } from './PriorityBadge'

type Filter = 'all' | 'unread'

/** Hộp thư thông báo của tài khoản đang đăng nhập (BM-022a), mới nhất ở trên. */
export function InboxPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.notifications')
  const [filter, setFilter] = useState<Filter>('all')
  const [category, setCategory] = useState<NotificationCategory | ''>('')
  const [page, setPage] = useState(0)
  const [failure, setFailure] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const notifications = useQuery(
    () => myNotifications({ unreadOnly: filter === 'unread' ? true : null, category, page, size: pageSize }),
    [filter, category, page, pageSize],
  )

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
        <span className={`bm-inbox__dot${item.read ? '' : ' bm-inbox__dot--unread'}`} aria-hidden="true" />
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
        {!item.read && (
          <button type="button" className="bm-btn bm-btn--link" disabled={disabled} onClick={onRead}>
            {t('inbox.markRead')}
            <span className="sr-only">: {item.title}</span>
          </button>
        )}
      </article>
    </li>
  )
}

import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  deleteNotification,
  NOTIFICATION_CATEGORIES,
  NOTIFICATION_TARGET_TYPES,
  publishNotification,
  searchManagedNotifications,
  type ManagedNotification,
  type NotificationCategory,
  type NotificationPriority,
  type NotificationStatus,
  type NotificationTargetType,
} from '../../api/notification'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { Dialog, FormDialog } from '../../components/Dialog'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { businessDateOf } from '../../lib/dates'
import { notifyNotificationsChanged } from '../../lib/events'
import { formatDateTime } from '../../lib/format'
import {
  compareDate,
  compareNumber,
  comparePriority,
  compareRank,
  compareText,
  matchesDateRange,
  matchesOptions,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { NotificationFormDialog } from './NotificationFormDialog'
import { PriorityBadge } from './PriorityBadge'
import { TargetSummary } from './targets'

const STATUSES: readonly NotificationStatus[] = ['DRAFT', 'PUBLISHED']
const PRIORITIES: readonly NotificationPriority[] = ['URGENT', 'IMPORTANT', 'NORMAL']
type DialogState = { kind: 'create' } | { kind: 'view'; item: ManagedNotification } | { kind: 'edit'; item: ManagedNotification } | { kind: 'publish'; item: ManagedNotification } | { kind: 'delete'; item: ManagedNotification }

const NOTIFICATION_COMPARATORS = {
  title: (a: ManagedNotification, b: ManagedNotification) => compareText(a.title, b.title),
  category: (a: ManagedNotification, b: ManagedNotification) => compareText(a.category, b.category),
  priority: (a: ManagedNotification, b: ManagedNotification) => comparePriority(a.priority, b.priority),
  targetType: (a: ManagedNotification, b: ManagedNotification) => compareText(a.targetType, b.targetType),
  status: (a: ManagedNotification, b: ManagedNotification) => compareRank(STATUSES)(a.status, b.status),
  readCount: (a: ManagedNotification, b: ManagedNotification) => compareNumber(a.readCount, b.readCount),
  time: (a: ManagedNotification, b: ManagedNotification) => compareDate(a.publishedAt ?? a.createdAt, b.publishedAt ?? b.createdAt),
}

/** Soạn, phát hành và theo dõi số người đã đọc thông báo (BM-022b): ADMIN, MANAGER, ACCOUNTANT. */
export function ManageNotificationsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.manageNotifications')
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<DialogState | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [titleFilter, setTitleFilter] = useState('')
  const [categoryMulti, setCategoryMulti] = useState<string[]>([])
  const [priorityMulti, setPriorityMulti] = useState<string[]>([])
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [targetMulti, setTargetMulti] = useState<string[]>([])
  const [timeRange, setTimeRange] = useState<DateRange>({ from: '', to: '' })

  const serverCategory = categoryMulti.length === 1 ? (categoryMulti[0] as NotificationCategory) : ''
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as NotificationStatus) : ''
  const serverTarget = targetMulti.length === 1 ? (targetMulti[0] as NotificationTargetType) : ''
  const hasClientFilter = Boolean(titleFilter.trim() || categoryMulti.length > 1 || priorityMulti.length > 0 || statusMulti.length > 1 || targetMulti.length > 1 || timeRange.from || timeRange.to)

  const list = useHybridPagedTable<ManagedNotification>({
    fetchPage: (p, size) =>
      searchManagedNotifications({ status: serverStatus, category: serverCategory, targetType: serverTarget, page: p, size }),
    deps: [serverStatus, serverCategory, serverTarget, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([titleFilter, categoryMulti, priorityMulti, statusMulti, targetMulti, timeRange]),
    clientFilter: (item) =>
      matchesText(item.title, titleFilter) &&
      matchesOptions(item.category, categoryMulti) &&
      matchesOptions(item.priority, priorityMulti) &&
      matchesOptions(item.status, statusMulti) &&
      matchesOptions(item.targetType, targetMulti) &&
      matchesDateRange(businessDateOf(item.publishedAt ?? item.createdAt), timeRange),
    comparators: NOTIFICATION_COMPARATORS,
  })

  function updateCategoryMulti(next: string[]) {
    setPage(0)
    setCategoryMulti(next)
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
  }

  function updateTargetMulti(next: string[]) {
    setPage(0)
    setTargetMulti(next)
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setTitleFilter('')
    setCategoryMulti([])
    setPriorityMulti([])
    setStatusMulti([])
    setTargetMulti([])
    setTimeRange({ from: '', to: '' })
  }

  const categoryOptions = NOTIFICATION_CATEGORIES.map((value) => ({ value, label: t(`enum.NotificationCategory.${value}`) }))
  const statusOptions = STATUSES.map((value) => ({ value, label: t(`enum.NotificationStatus.${value}`) }))
  const priorityOptions = PRIORITIES.map((value) => ({ value, label: t(`enum.NotificationPriority.${value}`) }))
  const targetOptions = NOTIFICATION_TARGET_TYPES.map((value) => ({ value, label: t(`enum.NotificationTargetType.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const out: FilterChip[] = []
    if (titleFilter.trim()) out.push({ id: 'title', label: `${t('notifications.title')}: ${titleFilter.trim()}`, onRemove: () => { setPage(0); setTitleFilter('') } })
    if (categoryMulti.length > 0) out.push({ id: 'category', label: `${t('notifications.category')}: ${categoryMulti.map((v) => t(`enum.NotificationCategory.${v as NotificationCategory}`)).join(', ')}`, onRemove: () => updateCategoryMulti([]) })
    if (priorityMulti.length > 0) out.push({ id: 'priority', label: `${t('notifications.priority')}: ${priorityMulti.map((v) => t(`enum.NotificationPriority.${v as NotificationPriority}`)).join(', ')}`, onRemove: () => { setPage(0); setPriorityMulti([]) } })
    if (targetMulti.length > 0) out.push({ id: 'target', label: `${t('notifications.targetType')}: ${targetMulti.map((v) => t(`enum.NotificationTargetType.${v as NotificationTargetType}`)).join(', ')}`, onRemove: () => updateTargetMulti([]) })
    if (statusMulti.length > 0) out.push({ id: 'status', label: `${t('notifications.status')}: ${statusMulti.map((v) => t(`enum.NotificationStatus.${v as NotificationStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (timeRange.from || timeRange.to) out.push({ id: 'time', label: `${t('notifications.time')}: ${timeRange.from || '…'} – ${timeRange.to || '…'}`, onRemove: () => { setPage(0); setTimeRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        title: t('notifications.title'),
        category: t('notifications.category'),
        priority: t('notifications.priority'),
        targetType: t('notifications.targetType'),
        status: t('notifications.status'),
        readCount: t('notifications.readStats'),
        time: t('notifications.time'),
      }
      out.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return out
  }, [titleFilter, categoryMulti, priorityMulti, targetMulti, statusMulti, timeRange, sort, t])

  return (
    <div>
      <PageHeader
        title={t('nav.manageNotifications')}
        description={t('notifications.description')}
        actions={
          <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'create' })}>
            {t('notifications.create')}
          </button>
        }
      />
      <section className="bm-card">
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={list} isEmpty={(data) => data.items.length === 0} empty={t('notifications.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 960 }}>
                  <caption>{t('notifications.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('notifications.title')}
                        columnKey="title"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: titleFilter, onChange: (v) => { setPage(0); setTitleFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('notifications.category')}
                        columnKey="category"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: categoryOptions, selected: categoryMulti, onChange: updateCategoryMulti }}
                      />
                      <ColumnHeader
                        label={t('notifications.priority')}
                        columnKey="priority"
                        sortMode="priority"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: priorityOptions, selected: priorityMulti, onChange: (next) => { setPage(0); setPriorityMulti(next) } }}
                      />
                      <ColumnHeader
                        label={t('notifications.targetType')}
                        columnKey="targetType"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: targetOptions, selected: targetMulti, onChange: updateTargetMulti }}
                      />
                      <ColumnHeader
                        label={t('notifications.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                      <ColumnHeader
                        label={t('notifications.readStats')}
                        columnKey="readCount"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                      />
                      <ColumnHeader
                        label={t('notifications.time')}
                        columnKey="time"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: timeRange.from, to: timeRange.to, onChange: (from, to) => { setPage(0); setTimeRange({ from, to }) } }}
                      />
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((item) => (
                      <tr key={item.messageId}>
                        <th scope="row">{item.title}</th>
                        <td>{t(`enum.NotificationCategory.${item.category}`)}</td>
                        <td>
                          <PriorityBadge priority={item.priority} showNormal />
                        </td>
                        <td>
                          <TargetSummary item={item} compact />
                        </td>
                        <td>
                          <StatusBadge status={item.status} label={t(`enum.NotificationStatus.${item.status}`)} />
                        </td>
                        <td className="bm-num">{item.status === 'PUBLISHED' ? `${item.readCount}/${item.recipientCount}` : '—'}</td>
                        <td className="bm-tabular">{formatDateTime(item.publishedAt ?? item.createdAt)}</td>
                        <td className="bm-actions">
                          <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'view', item })}>
                            {t('common.view')}
                            <span className="sr-only"> {item.title}</span>
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setPage} />
            </>
          )}
        </QueryContent>
      </section>

      {dialog?.kind === 'create' && <NotificationFormDialog onClose={() => setDialog(null)} onSaved={() => list.reload()} />}
      {dialog?.kind === 'edit' && <NotificationFormDialog notification={dialog.item} onClose={() => setDialog(null)} onSaved={() => list.reload()} />}
      {dialog?.kind === 'view' && (
        <ViewDialog
          item={dialog.item}
          onClose={() => setDialog(null)}
          onEdit={() => setDialog({ kind: 'edit', item: dialog.item })}
          onPublish={() => setDialog({ kind: 'publish', item: dialog.item })}
          onDelete={() => setDialog({ kind: 'delete', item: dialog.item })}
        />
      )}
      {dialog?.kind === 'publish' && (
        <FormDialog
          title={t('notifications.publishTitle')}
          submitLabel={t('notifications.publish')}
          onClose={() => setDialog(null)}
          onDone={() => {
            list.reload()
            notifyNotificationsChanged()
          }}
          onSubmit={async () => {
            await publishNotification(dialog.item.messageId)
          }}
        >
          <p>{t('notifications.publishEffect', { title: dialog.item.title })}</p>
        </FormDialog>
      )}
      {dialog?.kind === 'delete' && (
        <FormDialog
          title={t('notifications.deleteTitle')}
          submitLabel={t('notifications.delete')}
          tone="danger"
          onClose={() => setDialog(null)}
          onDone={list.reload}
          onSubmit={async () => {
            await deleteNotification(dialog.item.messageId)
          }}
        >
          <p>{t('notifications.deleteEffect', { title: dialog.item.title })}</p>
        </FormDialog>
      )}
    </div>
  )
}

function ViewDialog({
  item,
  onClose,
  onEdit,
  onPublish,
  onDelete,
}: {
  item: ManagedNotification
  onClose: () => void
  onEdit: () => void
  onPublish: () => void
  onDelete: () => void
}) {
  const { t } = useTranslation()
  return (
    <Dialog title={item.title} onClose={onClose}>
      <div className="bm-dialog__body">
        <div className="bm-row">
          <StatusBadge status={item.status} label={t(`enum.NotificationStatus.${item.status}`)} />
          <PriorityBadge priority={item.priority} />
          <span className="bm-chip">{t(`enum.NotificationCategory.${item.category}`)}</span>
        </div>
        <p className="bm-pre">{item.content}</p>
        <dl className="bm-dl">
          <div>
            <dt>{t('notifications.targetType')}</dt>
            <dd>
              <TargetSummary item={item} />
            </dd>
          </div>
          <div>
            <dt>{t('common.createdAt')}</dt>
            <dd className="bm-tabular">{formatDateTime(item.createdAt)}</dd>
          </div>
          <div>
            <dt>{t('notifications.publishedAt')}</dt>
            <dd className="bm-tabular">{formatDateTime(item.publishedAt)}</dd>
          </div>
          <div>
            <dt>{t('notifications.readStats')}</dt>
            <dd className="bm-tabular">{item.status === 'PUBLISHED' ? t('notifications.readOf', { read: item.readCount, total: item.recipientCount }) : '—'}</dd>
          </div>
        </dl>
        <div className="bm-dialog__actions">
          {item.status === 'DRAFT' && (
            <>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={onDelete}>
                {t('notifications.delete')}
              </button>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={onEdit}>
                {t('common.edit')}
              </button>
              <button type="button" className="bm-btn bm-btn--primary" onClick={onPublish}>
                {t('notifications.publish')}
              </button>
            </>
          )}
          {item.status === 'PUBLISHED' && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={onClose}>
              {t('common.close')}
            </button>
          )}
        </div>
      </div>
    </Dialog>
  )
}

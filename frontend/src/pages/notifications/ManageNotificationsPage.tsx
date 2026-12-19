import { useMemo, useState, type FormEvent } from 'react'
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
import { SelectField } from '../../components/form'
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
type Filters = { status: NotificationStatus | ''; category: NotificationCategory | ''; targetType: NotificationTargetType | '' }
type DialogState = { kind: 'create' } | { kind: 'view'; item: ManagedNotification } | { kind: 'edit'; item: ManagedNotification } | { kind: 'publish'; item: ManagedNotification } | { kind: 'delete'; item: ManagedNotification }

const NOTIFICATION_COMPARATORS = {
  title: (a: ManagedNotification, b: ManagedNotification) => compareText(a.title, b.title),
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
  const [draft, setDraft] = useState<Filters>({ status: '', category: '', targetType: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<DialogState | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [titleFilter, setTitleFilter] = useState('')
  const [priorityMulti, setPriorityMulti] = useState<string[]>([])
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [targetMulti, setTargetMulti] = useState<string[]>([])
  const [timeRange, setTimeRange] = useState<DateRange>({ from: '', to: '' })

  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as NotificationStatus) : statusMulti.length > 1 ? '' : filters.status
  const serverTarget = targetMulti.length === 1 ? (targetMulti[0] as NotificationTargetType) : targetMulti.length > 1 ? '' : filters.targetType
  const hasClientFilter = Boolean(titleFilter.trim() || priorityMulti.length > 0 || statusMulti.length > 1 || targetMulti.length > 1 || timeRange.from || timeRange.to)

  const list = useHybridPagedTable<ManagedNotification>({
    fetchPage: (p, size) =>
      searchManagedNotifications({ status: serverStatus, category: filters.category, targetType: serverTarget, page: p, size }),
    deps: [serverStatus, filters.category, serverTarget, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([titleFilter, priorityMulti, statusMulti, targetMulti, timeRange]),
    clientFilter: (item) =>
      matchesText(item.title, titleFilter) &&
      matchesOptions(item.priority, priorityMulti) &&
      matchesOptions(item.status, statusMulti) &&
      matchesOptions(item.targetType, targetMulti) &&
      matchesDateRange(businessDateOf(item.publishedAt ?? item.createdAt), timeRange),
    comparators: NOTIFICATION_COMPARATORS,
  })

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setStatusMulti(draft.status ? [draft.status] : [])
    setTargetMulti(draft.targetType ? [draft.targetType] : [])
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as NotificationStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function updateTargetMulti(next: string[]) {
    setPage(0)
    setTargetMulti(next)
    const single = next.length === 1 ? (next[0] as NotificationTargetType) : ''
    setDraft((d) => ({ ...d, targetType: single }))
    setFilters((f) => ({ ...f, targetType: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ status: '', category: '', targetType: '' })
    setFilters({ status: '', category: '', targetType: '' })
    setTitleFilter('')
    setPriorityMulti([])
    setStatusMulti([])
    setTargetMulti([])
    setTimeRange({ from: '', to: '' })
  }

  const statusOptions = STATUSES.map((value) => ({ value, label: t(`enum.NotificationStatus.${value}`) }))
  const priorityOptions = PRIORITIES.map((value) => ({ value, label: t(`enum.NotificationPriority.${value}`) }))
  const targetOptions = NOTIFICATION_TARGET_TYPES.map((value) => ({ value, label: t(`enum.NotificationTargetType.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const out: FilterChip[] = []
    if (titleFilter.trim()) out.push({ id: 'title', label: `${t('notifications.title')}: ${titleFilter.trim()}`, onRemove: () => { setPage(0); setTitleFilter('') } })
    if (priorityMulti.length > 0) out.push({ id: 'priority', label: `${t('notifications.priority')}: ${priorityMulti.map((v) => t(`enum.NotificationPriority.${v as NotificationPriority}`)).join(', ')}`, onRemove: () => { setPage(0); setPriorityMulti([]) } })
    if (targetMulti.length > 0) out.push({ id: 'target', label: `${t('notifications.targetType')}: ${targetMulti.map((v) => t(`enum.NotificationTargetType.${v as NotificationTargetType}`)).join(', ')}`, onRemove: () => updateTargetMulti([]) })
    if (statusMulti.length > 0) out.push({ id: 'status', label: `${t('notifications.status')}: ${statusMulti.map((v) => t(`enum.NotificationStatus.${v as NotificationStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (timeRange.from || timeRange.to) out.push({ id: 'time', label: `${t('notifications.time')}: ${timeRange.from || '…'} – ${timeRange.to || '…'}`, onRemove: () => { setPage(0); setTimeRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        title: t('notifications.title'),
        priority: t('notifications.priority'),
        targetType: t('notifications.targetType'),
        status: t('notifications.status'),
        readCount: t('notifications.readStats'),
        time: t('notifications.time'),
      }
      out.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return out
  }, [titleFilter, priorityMulti, targetMulti, statusMulti, timeRange, sort, t])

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
        <form className="bm-filters" onSubmit={apply} role="search">
          <SelectField<NotificationStatus>
            label={t('notifications.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={statusOptions}
            placeholder={t('form.all')}
          />
          <SelectField<NotificationCategory>
            label={t('notifications.category')}
            value={draft.category}
            onChange={(category) => setDraft({ ...draft, category })}
            options={NOTIFICATION_CATEGORIES.map((value) => ({ value, label: t(`enum.NotificationCategory.${value}`) }))}
            placeholder={t('form.all')}
          />
          <SelectField<NotificationTargetType>
            label={t('notifications.targetType')}
            value={draft.targetType}
            onChange={(targetType) => setDraft({ ...draft, targetType })}
            options={targetOptions}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={list} isEmpty={(data) => data.items.length === 0} empty={t('notifications.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 920 }}>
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
                        <th scope="row">
                          <span>{item.title}</span>
                          <div className="bm-hint">{t(`enum.NotificationCategory.${item.category}`)}</div>
                        </th>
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

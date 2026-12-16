import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { RoleCode } from '../../api/auth'
import {
  deleteNotification,
  NOTIFICATION_CATEGORIES,
  NOTIFICATION_TARGET_TYPES,
  publishNotification,
  searchManagedNotifications,
  type ManagedNotification,
  type NotificationCategory,
  type NotificationStatus,
  type NotificationTargetType,
} from '../../api/notification'
import { PAGE_SIZE } from '../../api/page'
import { StatusBadge } from '../../components/Badge'
import { Dialog, FormDialog } from '../../components/Dialog'
import { SelectField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { notifyNotificationsChanged } from '../../lib/events'
import { formatDateTime } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { NotificationFormDialog } from './NotificationFormDialog'
import { PriorityBadge } from './PriorityBadge'

const STATUSES: readonly NotificationStatus[] = ['DRAFT', 'PUBLISHED']
const ROLE_CODES: readonly string[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const isRoleCode = (value: string): value is RoleCode => ROLE_CODES.includes(value)
type Filters = { status: NotificationStatus | ''; category: NotificationCategory | ''; targetType: NotificationTargetType | '' }
type DialogState = { kind: 'create' } | { kind: 'view'; item: ManagedNotification } | { kind: 'edit'; item: ManagedNotification } | { kind: 'publish'; item: ManagedNotification } | { kind: 'delete'; item: ManagedNotification }

/** Soạn, phát hành và theo dõi số người đã đọc thông báo (BM-022b): ADMIN, MANAGER, ACCOUNTANT. */
export function ManageNotificationsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.manageNotifications')
  const [draft, setDraft] = useState<Filters>({ status: '', category: '', targetType: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<DialogState | null>(null)
  const list = useQuery(() => searchManagedNotifications({ ...filters, page, size: PAGE_SIZE }), [filters, page])

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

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
            options={STATUSES.map((value) => ({ value, label: t(`enum.NotificationStatus.${value}`) }))}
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
            options={NOTIFICATION_TARGET_TYPES.map((value) => ({ value, label: t(`enum.NotificationTargetType.${value}`) }))}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={list} isEmpty={(data) => data.items.length === 0} empty={t('notifications.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 860 }}>
                  <caption>{t('notifications.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('notifications.title')}</th>
                      <th scope="col">{t('notifications.targetType')}</th>
                      <th scope="col">{t('notifications.status')}</th>
                      <th scope="col" className="bm-num">
                        {t('notifications.readStats')}
                      </th>
                      <th scope="col">{t('notifications.time')}</th>
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((item) => (
                      <tr key={item.messageId}>
                        <th scope="row">
                          <span className="bm-row">
                            {item.title}
                            <PriorityBadge priority={item.priority} />
                          </span>
                          <div className="bm-hint">{t(`enum.NotificationCategory.${item.category}`)}</div>
                        </th>
                        <td>
                          <TargetSummary item={item} />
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

function TargetSummary({ item }: { item: ManagedNotification }) {
  const { t } = useTranslation()
  const values =
    item.targetType === 'BY_ROLE'
      ? item.targetValues.map((role) => (isRoleCode(role) ? t(`enum.RoleCode.${role}`) : role)).join(', ')
      : item.targetValues.join(', ')
  return (
    <span>
      {t(`enum.NotificationTargetType.${item.targetType}`)}
      {values && <div className="bm-hint">{values}</div>}
    </span>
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
              {item.unitAudience && <div className="bm-hint">{t(`enum.UnitAudience.${item.unitAudience}`)}</div>}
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

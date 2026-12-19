import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  cancelHouseholdChange,
  cancelLeave,
  cancelOccupancyChange,
  listHouseholdChanges,
  listOccupancyChanges,
  type Household,
  type HouseholdChange,
  type OccupancyChange,
} from '../../api/residency'
import { Badge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { isFuture } from '../../lib/dates'
import { formatDate, formatDateTime } from '../../lib/format'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'

type Props = { household: Household; writable: boolean; onChanged: () => void }
type Pending = { kind: 'household'; change: HouseholdChange } | { kind: 'occupancy'; change: OccupancyChange }

/** Trạng thái một sự kiện biến động: đã hủy, đã lên lịch (ngày sau hôm nay) hoặc đã có hiệu lực. */
function ChangeStatus({ effectiveOn, cancelledAt }: { effectiveOn: string; cancelledAt: string | null }) {
  const { t } = useTranslation()
  if (cancelledAt) return <Badge tone="neutral" label={t('history.cancelled')} hollow />
  if (isFuture(effectiveOn)) return <Badge tone="info" label={t('period.scheduled')} hollow />
  return <Badge tone="success" label={t('history.effective')} />
}

const canCancel = (change: { effectiveOn: string; cancelledAt: string | null }) => !change.cancelledAt && isFuture(change.effectiveOn)

/**
 * Lịch sử đặt/hủy biến động. Chỉ hủy được lịch chưa tới ngày và phải hủy theo thứ tự ngược
 * (bước sau trước); server từ chối nếu còn thay đổi phụ thuộc (BM-008d, BM-009b).
 */
export function HistoryTab({ household, writable, onChanged }: Props) {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  const [memberPage, setMemberPage] = useState(0)
  const [occupancyPage, setOccupancyPage] = useState(0)
  const [pending, setPending] = useState<Pending | null>(null)
  const memberChanges = useQuery(() => listHouseholdChanges(household.householdId, memberPage, pageSize), [household.householdId, memberPage, pageSize])
  const occupancyChanges = useQuery(() => listOccupancyChanges(household.householdId, occupancyPage, pageSize), [household.householdId, occupancyPage, pageSize])

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      {writable && <p className="bm-hint">{t('history.cancelRule')}</p>}
      <section className="bm-card" aria-labelledby="member-changes">
        <div className="bm-card__header">
          <h2 id="member-changes" className="bm-card__title">
            {t('history.memberChanges')}
          </h2>
        </div>
        <QueryContent query={memberChanges} isEmpty={(data) => data.items.length === 0} empty={t('history.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 820 }}>
                  <thead>
                    <tr>
                      <th scope="col">{t('history.type')}</th>
                      <th scope="col">{t('history.effectiveOn')}</th>
                      <th scope="col">{t('history.from')}</th>
                      <th scope="col">{t('history.to')}</th>
                      <th scope="col">{t('common.recordedAt')}</th>
                      <th scope="col">{t('period.status')}</th>
                      {writable && (
                        <th scope="col" className="bm-actions">
                          {t('common.actions')}
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((change) => (
                      <tr key={change.changeId}>
                        <th scope="row">{t(`enum.HouseholdChangeType.${change.type}`)}</th>
                        <td className="bm-tabular">{formatDate(change.effectiveOn)}</td>
                        <td>
                          <PersonName id={change.sourcePersonId} />
                        </td>
                        <td>{change.targetPersonId ? <PersonName id={change.targetPersonId} /> : '—'}</td>
                        <td className="bm-tabular">
                          {formatDateTime(change.recordedAt)} <span className="bm-muted">· #{change.recordedByAccountId}</span>
                        </td>
                        <td>
                          <ChangeStatus effectiveOn={change.effectiveOn} cancelledAt={change.cancelledAt} />
                        </td>
                        {writable && (
                          <td className="bm-actions">
                            {canCancel(change) && (
                              <button type="button" className="bm-btn bm-btn--link" onClick={() => setPending({ kind: 'household', change })}>
                                {t('history.cancel')}
                              </button>
                            )}
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setMemberPage} />
            </>
          )}
        </QueryContent>
      </section>

      <section className="bm-card" aria-labelledby="occupancy-changes">
        <div className="bm-card__header">
          <h2 id="occupancy-changes" className="bm-card__title">
            {t('history.occupancyChanges')}
          </h2>
        </div>
        <QueryContent query={occupancyChanges} isEmpty={(data) => data.items.length === 0} empty={t('history.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 680 }}>
                  <thead>
                    <tr>
                      <th scope="col">{t('history.type')}</th>
                      <th scope="col">{t('history.effectiveOn')}</th>
                      <th scope="col">{t('common.recordedAt')}</th>
                      <th scope="col">{t('period.status')}</th>
                      {writable && (
                        <th scope="col" className="bm-actions">
                          {t('common.actions')}
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((change) => (
                      <tr key={change.changeId}>
                        <th scope="row">{t(`enum.OccupancyChangeType.${change.type}`)}</th>
                        <td className="bm-tabular">{formatDate(change.effectiveOn)}</td>
                        <td className="bm-tabular">
                          {formatDateTime(change.recordedAt)} <span className="bm-muted">· #{change.recordedByAccountId}</span>
                        </td>
                        <td>
                          <ChangeStatus effectiveOn={change.effectiveOn} cancelledAt={change.cancelledAt} />
                        </td>
                        {writable && (
                          <td className="bm-actions">
                            {canCancel(change) && (
                              <button type="button" className="bm-btn bm-btn--link" onClick={() => setPending({ kind: 'occupancy', change })}>
                                {t('history.cancel')}
                              </button>
                            )}
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setOccupancyPage} />
            </>
          )}
        </QueryContent>
      </section>

      {pending && (
        <FormDialog
          title={t('history.cancelTitle')}
          submitLabel={t('history.cancel')}
          tone="danger"
          onClose={() => setPending(null)}
          onDone={onChanged}
          onSubmit={async () => {
            if (pending.kind === 'occupancy') await cancelOccupancyChange(household.householdId, pending.change.changeId)
            // Lịch rời thành viên hủy qua membership nguồn; đổi chủ hộ hủy qua changeId (residency.md).
            else if (pending.change.type === 'LEAVE') await cancelLeave(household.householdId, pending.change.sourceMembershipId)
            else await cancelHouseholdChange(household.householdId, pending.change.changeId)
          }}
        >
          <p>
            {t('history.cancelEffect', {
              type:
                pending.kind === 'occupancy'
                  ? t(`enum.OccupancyChangeType.${pending.change.type}`)
                  : t(`enum.HouseholdChangeType.${pending.change.type}`),
              date: formatDate(pending.change.effectiveOn),
            })}
          </p>
        </FormDialog>
      )}
    </div>
  )
}

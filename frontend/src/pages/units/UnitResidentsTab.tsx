import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { listUnitOccupancies, type Occupancy } from '../../api/residency'
import { PeriodBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { HouseholdRef } from '../../components/refs'
import { periodState } from '../../lib/dates'
import { formatDateTime, formatPeriod } from '../../lib/format'
import { compareDate, matchesOptions, type SortState } from '../../lib/tableSort'
import { useHybridPagedTable } from '../../lib/useTableData'

const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const

const OCCUPANCY_COMPARATORS = {
  validFrom: (a: Occupancy, b: Occupancy) => compareDate(a.validFrom, b.validFrom),
  recordedAt: (a: Occupancy, b: Occupancy) => compareDate(a.recordedAt, b.recordedAt),
}

/** Lịch sử hộ ở căn (BM-009). Chỉ xem; thay đổi cư trú làm từ trang của hộ. */
export function UnitResidentsTab({ unitId }: { unitId: number }) {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState<SortState>(null)
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))

  const occupancies = useHybridPagedTable<Occupancy>({
    fetchPage: (p, size) => listUnitOccupancies(unitId, { page: p, size }),
    deps: [unitId],
    page,
    sort,
    hasClientFilter: statusFilter.length > 0,
    clientFilterKey: JSON.stringify(statusFilter),
    clientFilter: (o) => matchesOptions(periodState(o.validFrom, o.validTo), statusFilter),
    comparators: OCCUPANCY_COMPARATORS,
  })
  return (
    <section className="bm-card" aria-labelledby="residents-title">
      <div className="bm-card__header">
        <h2 id="residents-title" className="bm-card__title">
          {t('units.residentsTitle')}
        </h2>
      </div>
      <p className="bm-card__body bm-hint" style={{ paddingBottom: 0 }}>
        {t('units.residentsHint')}
      </p>
      <QueryContent query={occupancies} isEmpty={(data) => data.items.length === 0} empty={t('units.residentsEmpty')}>
        {(data) => (
          <>
            <div className="bm-table-wrap">
              <table className="bm-table" style={{ minWidth: 640 }}>
                <thead>
                  <tr>
                    <th scope="col">{t('households.householdCode')}</th>
                    <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={(next) => { setPage(0); setSort(next) }} />
                    <ColumnHeader
                      label={t('period.status')}
                      columnKey="status"
                      filter={{ kind: 'options', options: statusOptions, selected: statusFilter, onChange: (next) => { setPage(0); setStatusFilter(next) } }}
                    />
                    <ColumnHeader label={t('common.recordedAt')} columnKey="recordedAt" sortMode="date" sort={sort} onSort={(next) => { setPage(0); setSort(next) }} />
                  </tr>
                </thead>
                <tbody>
                  {data.items.map((occupancy) => (
                    <tr key={occupancy.occupancyId}>
                      <th scope="row">
                        <HouseholdRef id={occupancy.householdId} />
                      </th>
                      <td className="bm-tabular">{formatPeriod(occupancy.validFrom, occupancy.validTo)}</td>
                      <td>
                        <PeriodBadge validFrom={occupancy.validFrom} validTo={occupancy.validTo} />
                      </td>
                      <td className="bm-tabular">{formatDateTime(occupancy.recordedAt)}</td>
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
  )
}

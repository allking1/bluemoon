import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fetchAllPages } from '../../api/page'
import type { Unit } from '../../api/property'
import { leaveOccupancy, listHouseholdOccupancies, moveIn, transferOccupancy, type Household, type Occupancy } from '../../api/residency'
import { PeriodBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { DateField } from '../../components/form'
import { Pagination } from '../../components/Pagination'
import { UnitPicker } from '../../components/pickers'
import { ErrorState, QueryContent } from '../../components/QueryStates'
import { UnitRef } from '../../components/refs'
import { addDaysIso, periodState, todayIso } from '../../lib/dates'
import { formatDate, formatDateTime, formatPeriod } from '../../lib/format'
import { compareDate, matchesOptions, type SortState } from '../../lib/tableSort'
import { useHybridPagedTable } from '../../lib/useTableData'
import { useQuery } from '../../lib/useQuery'
import { after, first, hasErrors, requiredDate } from '../../lib/validation'

type Props = { household: Household; writable: boolean; onChanged: () => void }
type Dialog = { kind: 'moveIn' } | { kind: 'transfer'; open: Occupancy } | { kind: 'leave'; occupancy: Occupancy }
const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const

const RESIDENCE_COMPARATORS = {
  validFrom: (a: Occupancy, b: Occupancy) => compareDate(a.validFrom, b.validFrom),
  recordedAt: (a: Occupancy, b: Occupancy) => compareDate(a.recordedAt, b.recordedAt),
}

/** Căn ở chính của hộ: tối đa một căn mỗi ngày; độc lập với sở hữu (BM-009, L-05). */
export function ResidenceTab({ household, writable, onChanged }: Props) {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))
  const hasClientFilter = statusFilter.length > 0
  const occupancies = useHybridPagedTable<Occupancy>({
    fetchPage: (page, size) => listHouseholdOccupancies(household.householdId, { page, size }),
    deps: [household.householdId],
    page,
    sort,
    maxClientRecords: Number.POSITIVE_INFINITY,
    hasClientFilter,
    clientFilterKey: JSON.stringify(statusFilter),
    clientFilter: (item) => matchesOptions(periodState(item.validFrom, item.validTo), statusFilter),
    comparators: RESIDENCE_COMPARATORS,
  })
  const actionOccupancies = useQuery(async () => writable
    ? (await fetchAllPages((page, size) =>
      listHouseholdOccupancies(household.householdId, { page, size }), Number.POSITIVE_INFINITY)).items
    : [], [household.householdId, writable])
  const open = actionOccupancies.data?.find((item) => item.validTo === null)
  const current = actionOccupancies.data?.find((item) => periodState(item.validFrom, item.validTo) === 'current')

  function updateSort(next: SortState) {
    setPage(0)
    setSort(next)
  }

  return (
    <section className="bm-card" aria-labelledby="residence-title">
      <div className="bm-card__header">
        <h2 id="residence-title" className="bm-card__title">
          {t('residence.title')}
        </h2>
        {writable && actionOccupancies.data !== undefined && !actionOccupancies.loading && !actionOccupancies.error && (
          <div className="bm-row">
            {open ? (
              <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'transfer', open })}>
                {t('residence.transfer')}
              </button>
            ) : (
              <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'moveIn' })}>
                {t('residence.moveIn')}
              </button>
            )}
          </div>
        )}
      </div>
      {writable && Boolean(actionOccupancies.error) &&
        <ErrorState error={actionOccupancies.error} onRetry={actionOccupancies.reload} />}
      <p className="bm-card__body bm-hint" style={{ paddingBottom: 0 }}>
        {t('residence.independentOfOwnership')}
      </p>
      <QueryContent query={occupancies} isEmpty={(data) => data.items.length === 0 && !hasClientFilter} empty={t('residence.empty')}>
        {(data) => (
          <>
            <div className="bm-table-wrap">
              <table className="bm-table" style={{ minWidth: 680 }}>
                <thead>
                  <tr>
                    <th scope="col">{t('residence.unit')}</th>
                    <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={updateSort} />
                    <ColumnHeader
                      label={t('period.status')}
                      columnKey="status"
                      filter={{ kind: 'options', options: statusOptions, selected: statusFilter,
                        onChange: (next) => { setPage(0); setStatusFilter(next) } }}
                    />
                    <ColumnHeader label={t('common.recordedAt')} columnKey="recordedAt" sortMode="date" sort={sort} onSort={updateSort} />
                    {writable && (
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    )}
                  </tr>
                </thead>
                <tbody>
                  {data.items.length === 0 && <tr><td colSpan={writable ? 5 : 4}>{t('table.noResults')}</td></tr>}
                  {data.items.map((occupancy) => (
                    <tr key={occupancy.occupancyId}>
                      <th scope="row">
                        <UnitRef id={occupancy.unitId} />
                      </th>
                      <td className="bm-tabular">{formatPeriod(occupancy.validFrom, occupancy.validTo)}</td>
                      <td>
                        <PeriodBadge validFrom={occupancy.validFrom} validTo={occupancy.validTo} />
                      </td>
                      <td className="bm-tabular">{formatDateTime(occupancy.recordedAt)}</td>
                      {writable && (
                        <td className="bm-actions">
                          {occupancy.validTo === null && (
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'leave', occupancy })}>
                              {t('residence.leave')}
                            </button>
                          )}
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination data={data} onPage={setPage} />
          </>
        )}
      </QueryContent>

      {dialog?.kind === 'moveIn' && <UnitChangeDialog household={household} onClose={() => setDialog(null)} onDone={onChanged} />}
      {dialog?.kind === 'transfer' && <UnitChangeDialog household={household} open={dialog.open} current={current} onClose={() => setDialog(null)} onDone={onChanged} />}
      {dialog?.kind === 'leave' && (
        <LeaveUnitDialog householdId={household.householdId} occupancy={dialog.occupancy} onClose={() => setDialog(null)} onDone={onChanged} />
      )}
    </section>
  )
}

/** Nhận căn (chưa có căn đang mở) hoặc chuyển căn (đóng căn cũ, mở căn mới cùng ngày). */
function UnitChangeDialog({ household, open, current, onClose, onDone }: {
  household: Household; open?: Occupancy; current?: Occupancy; onClose: () => void; onDone: () => void
}) {
  const { t } = useTranslation()
  const [unit, setUnit] = useState<Unit | null>(null)
  const [date, setDate] = useState(() => defaultChangeDate(open?.validFrom))
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const scheduled = open && periodState(open.validFrom, open.validTo) === 'scheduled' ? open : undefined
  const currentUnit = open && !scheduled ? open : current
  return (
    <FormDialog
      title={open ? t('residence.transferTitle', { code: household.householdCode }) : t('residence.moveInTitle', { code: household.householdCode })}
      submitLabel={open ? t('residence.transfer') : t('residence.moveIn')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          unit: !unit ? t('validation.selectUnit') : open && unit.id === open.unitId ? t('residence.sameUnit') : null,
          date: first(requiredDate(date), open ? after(date, open.validFrom) : null),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!unit) return
        if (open) await transferOccupancy(household.householdId, { unitId: unit.id, transferDate: date })
        else await moveIn(household.householdId, { unitId: unit.id, validFrom: date })
      }}
    >
      {currentUnit && (
        <p className="bm-muted">
          {t('residence.currentUnit')}: <UnitRef id={currentUnit.unitId} /> · {formatPeriod(currentUnit.validFrom, currentUnit.validTo)}
        </p>
      )}
      {scheduled && (
        <p className="bm-muted">
          {t('residence.scheduledUnit')}: <UnitRef id={scheduled.unitId} /> · {t('period.startedOn', { date: formatDate(scheduled.validFrom) })}
        </p>
      )}
      <UnitPicker label={open ? t('residence.newUnit') : t('residence.unit')} value={unit} onChange={setUnit} error={errors.unit} residentialOnly />
      <DateField
        label={open ? t('residence.transferDate') : t('residence.moveInDate')}
        value={date}
        onChange={setDate}
        error={errors.date}
        hint={t('residence.anyDateHint')}
      />
    </FormDialog>
  )
}

function LeaveUnitDialog({ householdId, occupancy, onClose, onDone }: { householdId: number; occupancy: Occupancy; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [validTo, setValidTo] = useState(() => defaultChangeDate(occupancy.validFrom))
  const [error, setError] = useState<string | null>(null)
  const scheduled = periodState(occupancy.validFrom, occupancy.validTo) === 'scheduled'
  return (
    <FormDialog
      title={t('residence.leaveTitle')}
      submitLabel={t('residence.leave')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(requiredDate(validTo), after(validTo, occupancy.validFrom))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await leaveOccupancy(householdId, occupancy.occupancyId, validTo)
      }}
    >
      <p>
        {t(scheduled ? 'residence.scheduledUnit' : 'residence.currentUnit')}: <UnitRef id={occupancy.unitId} /> · {t('period.startedOn', { date: formatDate(occupancy.validFrom) })}
      </p>
      <DateField label={t('residence.leaveDate')} value={validTo} onChange={setValidTo} error={error} hint={t('residence.leaveDateHint')} />
    </FormDialog>
  )
}

function defaultChangeDate(validFrom?: string): string {
  const today = todayIso()
  return validFrom && validFrom >= today ? addDaysIso(validFrom, 1) : today
}

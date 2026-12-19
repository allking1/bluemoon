import { useMemo, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import type { Person } from '../../api/identity'
import { createHousehold, searchHouseholds, type Household, type HouseholdStatus } from '../../api/residency'
import { useIsManager } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { PersonPicker } from '../../components/pickers'
import { QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { todayIso } from '../../lib/dates'
import { formatDate } from '../../lib/format'
import {
  compareDate,
  compareRank,
  compareText,
  matchesDateRange,
  matchesOptions,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { first, hasErrors, maxLength, required, requiredDate } from '../../lib/validation'

const STATUSES: readonly HouseholdStatus[] = ['ACTIVE', 'CLOSED']

const HOUSEHOLD_COMPARATORS = {
  householdCode: (a: Household, b: Household) => compareText(a.householdCode, b.householdCode),
  validFrom: (a: Household, b: Household) => compareDate(a.validFrom, b.validFrom),
  status: (a: Household, b: Household) => compareRank(STATUSES)(a.status, b.status),
  closedOn: (a: Household, b: Household) => compareDate(a.closedOn, b.closedOn),
}

export function HouseholdsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.households')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<{ householdCode: string; status: HouseholdStatus | '' }>({ householdCode: '', status: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const [sort, setSort] = useState<SortState>(null)
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [headRange, setHeadRange] = useState<DateRange>({ from: '', to: '' })
  const [closedRange, setClosedRange] = useState<DateRange>({ from: '', to: '' })

  const hasClientFilter = Boolean(statusMulti.length > 1 || headRange.from || headRange.to || closedRange.from || closedRange.to)
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as HouseholdStatus) : statusMulti.length > 1 ? '' : filters.status

  const households = useHybridPagedTable<Household>({
    fetchPage: (p, size) => searchHouseholds({ householdCode: filters.householdCode.trim(), status: serverStatus, page: p, size }),
    deps: [filters.householdCode, serverStatus, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([statusMulti, headRange, closedRange]),
    clientFilter: (h) =>
      matchesOptions(h.status, statusMulti) &&
      matchesDateRange(h.validFrom, headRange) &&
      matchesDateRange(h.closedOn, closedRange),
    comparators: HOUSEHOLD_COMPARATORS,
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setStatusMulti(draft.status ? [draft.status] : [])
  }

  function updateCode(householdCode: string) {
    setPage(0)
    setDraft((d) => ({ ...d, householdCode }))
    setFilters((f) => ({ ...f, householdCode }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as HouseholdStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ householdCode: '', status: '' })
    setFilters({ householdCode: '', status: '' })
    setStatusMulti([])
    setHeadRange({ from: '', to: '' })
    setClosedRange({ from: '', to: '' })
  }

  const statusOptions = STATUSES.map((value) => ({ value, label: t(`enum.HouseholdStatus.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.householdCode.trim()) list.push({ id: 'code', label: `${t('households.householdCode')}: ${filters.householdCode.trim()}`, onRemove: () => updateCode('') })
    if (headRange.from || headRange.to) list.push({ id: 'headSince', label: `${t('households.headSince')}: ${headRange.from || '…'} – ${headRange.to || '…'}`, onRemove: () => { setPage(0); setHeadRange({ from: '', to: '' }) } })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('households.status')}: ${statusMulti.map((v) => t(`enum.HouseholdStatus.${v as HouseholdStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (closedRange.from || closedRange.to) list.push({ id: 'closed', label: `${t('households.closedOn')}: ${closedRange.from || '…'} – ${closedRange.to || '…'}`, onRemove: () => { setPage(0); setClosedRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        householdCode: t('households.householdCode'),
        validFrom: t('households.headSince'),
        status: t('households.status'),
        closedOn: t('households.closedOn'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, headRange, statusMulti, closedRange, sort, t])

  return (
    <div>
      <PageHeader
        title={t('nav.households')}
        description={t('households.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setCreating(true)}>
              {t('households.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={applyFilters} role="search">
          <TextField label={t('households.householdCode')} value={draft.householdCode} onChange={(householdCode) => setDraft({ ...draft, householdCode })} />
          <SelectField<HouseholdStatus>
            label={t('households.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={statusOptions}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={households} isEmpty={(data) => data.items.length === 0} empty={t('households.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 720 }}>
                  <caption>{t('households.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('households.householdCode')}
                        columnKey="householdCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.householdCode, onChange: updateCode }}
                      />
                      <th scope="col">{t('households.head')}</th>
                      <ColumnHeader
                        label={t('households.headSince')}
                        columnKey="validFrom"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: headRange.from, to: headRange.to, onChange: (from, to) => { setPage(0); setHeadRange({ from, to }) } }}
                      />
                      <ColumnHeader
                        label={t('households.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                      <ColumnHeader
                        label={t('households.closedOn')}
                        columnKey="closedOn"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: closedRange.from, to: closedRange.to, onChange: (from, to) => { setPage(0); setClosedRange({ from, to }) } }}
                      />
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((household) => (
                      <tr key={household.householdId}>
                        <th scope="row">
                          <Link to={`/households/${household.householdId}`} style={{ textDecoration: 'none' }}>
                            {household.householdCode}
                          </Link>
                        </th>
                        <td>{household.headPersonId ? <PersonName id={household.headPersonId} /> : '—'}</td>
                        <td className="bm-tabular">{formatDate(household.validFrom)}</td>
                        <td>
                          <StatusBadge status={household.status} label={t(`enum.HouseholdStatus.${household.status}`)} />
                        </td>
                        <td className="bm-tabular">{formatDate(household.closedOn)}</td>
                        <td className="bm-actions">
                          <Link to={`/households/${household.householdId}`}>
                            {t('common.view')}
                            <span className="sr-only"> {household.householdCode}</span>
                          </Link>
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
      {creating && <CreateHouseholdDialog onClose={() => setCreating(false)} onCreated={(id) => navigate(`/households/${id}`)} />}
    </div>
  )
}

/** Tạo hộ cùng chủ hộ ban đầu trong một transaction; ngày bắt đầu có thể ở quá khứ hoặc tương lai (BM-008). */
function CreateHouseholdDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (id: number) => void }) {
  const { t } = useTranslation()
  const [code, setCode] = useState('')
  const [head, setHead] = useState<Person | null>(null)
  const [validFrom, setValidFrom] = useState(todayIso())
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  // Ref thay vì state: onDone chạy ngay sau onSubmit, trước khi state kịp cập nhật.
  const createdId = useRef<number | null>(null)

  return (
    <FormDialog
      title={t('households.createTitle')}
      submitLabel={t('households.create')}
      onClose={onClose}
      onDone={() => createdId.current !== null && onCreated(createdId.current)}
      validate={() => {
        const result = {
          code: first(required(code), maxLength(code, 40)),
          head: head ? null : t('validation.selectPerson'),
          validFrom: requiredDate(validFrom),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!head) return
        const created = await createHousehold({ householdCode: code.trim(), headPersonId: head.id, validFrom })
        createdId.current = created.householdId
      }}
    >
      <TextField label={t('households.householdCode')} value={code} onChange={setCode} error={errors.code} />
      <PersonPicker label={t('households.head')} value={head} onChange={setHead} error={errors.head} />
      <DateField label={t('households.headSince')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} hint={t('households.anyDateHint')} />
    </FormDialog>
  )
}

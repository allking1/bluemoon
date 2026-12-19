import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { searchUnits, UNIT_TYPES, type Unit, type UnitStatus, type UnitType } from '../../api/property'
import { useIsManager } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatArea } from '../../lib/format'
import { compareNumber, compareRank, compareText, matchesOptions, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { integerBetween } from '../../lib/validation'
import { UnitFormDialog } from './UnitFormDialog'

const STATUSES: readonly UnitStatus[] = ['DRAFT', 'ACTIVE']

type Filters = { unitCode: string; floor: string; unitType: UnitType | ''; status: UnitStatus | '' }

const UNIT_COMPARATORS = {
  unitCode: (a: Unit, b: Unit) => compareText(a.unitCode, b.unitCode),
  floorNumber: (a: Unit, b: Unit) => compareNumber(a.floorNumber, b.floorNumber),
  unitType: (a: Unit, b: Unit) => compareText(a.unitType, b.unitType),
  billableAreaM2: (a: Unit, b: Unit) => compareNumber(a.billableAreaM2, b.billableAreaM2),
  status: (a: Unit, b: Unit) => compareRank(STATUSES)(a.status, b.status),
}

export function UnitsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.units')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const initialStatus = params.get('status')
  const [draft, setDraft] = useState<Filters>({
    unitCode: '',
    floor: '',
    unitType: '',
    status: initialStatus === 'DRAFT' || initialStatus === 'ACTIVE' ? initialStatus : '',
  })
  const [filters, setFilters] = useState(draft)
  const [floorError, setFloorError] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const [sort, setSort] = useState<SortState>(null)
  const [typeMulti, setTypeMulti] = useState<string[]>(filters.unitType ? [filters.unitType] : [])
  const [statusMulti, setStatusMulti] = useState<string[]>(filters.status ? [filters.status] : [])

  const serverUnitType = typeMulti.length === 1 ? (typeMulti[0] as UnitType) : filters.unitType
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as UnitStatus) : filters.status
  const hasClientFilter = typeMulti.length > 1 || statusMulti.length > 1

  const units = useHybridPagedTable<Unit>({
    fetchPage: (p, size) =>
      searchUnits({
        unitCode: filters.unitCode.trim(),
        floorNumber: filters.floor.trim() ? Number(filters.floor) : null,
        unitType: typeMulti.length === 1 ? (typeMulti[0] as UnitType) : typeMulti.length > 1 ? '' : filters.unitType,
        status: statusMulti.length === 1 ? (statusMulti[0] as UnitStatus) : statusMulti.length > 1 ? '' : filters.status,
        page: p,
        size,
      }),
    deps: [filters.unitCode, filters.floor, serverUnitType, serverStatus, typeMulti.length > 1, statusMulti.length > 1],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([typeMulti, statusMulti]),
    clientFilter: (unit) => matchesOptions(unit.unitType, typeMulti) && matchesOptions(unit.status, statusMulti),
    comparators: UNIT_COMPARATORS,
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const error = draft.floor.trim() ? integerBetween(draft.floor, -5, 200) : null
    setFloorError(error)
    if (error) return
    setPage(0)
    setFilters(draft)
    setTypeMulti(draft.unitType ? [draft.unitType] : [])
    setStatusMulti(draft.status ? [draft.status] : [])
  }

  function updateUnitCode(unitCode: string) {
    setPage(0)
    setDraft((d) => ({ ...d, unitCode }))
    setFilters((f) => ({ ...f, unitCode }))
  }

  function updateFloor(floor: string) {
    const trimmed = floor.trim()
    if (trimmed && integerBetween(trimmed, -5, 200)) return
    setFloorError(null)
    setPage(0)
    setDraft((d) => ({ ...d, floor }))
    setFilters((f) => ({ ...f, floor }))
  }

  function updateTypeMulti(next: string[]) {
    setPage(0)
    setTypeMulti(next)
    const single = next.length === 1 ? (next[0] as UnitType) : ''
    setDraft((d) => ({ ...d, unitType: single }))
    setFilters((f) => ({ ...f, unitType: single }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as UnitStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setFloorError(null)
    const empty: Filters = { unitCode: '', floor: '', unitType: '', status: '' }
    setDraft(empty)
    setFilters(empty)
    setTypeMulti([])
    setStatusMulti([])
  }

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.unitCode.trim()) {
      list.push({ id: 'unitCode', label: `${t('units.unitCode')}: ${filters.unitCode.trim()}`, onRemove: () => updateUnitCode('') })
    }
    if (filters.floor.trim()) {
      list.push({ id: 'floor', label: `${t('units.floor')}: ${filters.floor.trim()}`, onRemove: () => updateFloor('') })
    }
    if (typeMulti.length > 0) {
      list.push({
        id: 'unitType',
        label: `${t('units.unitType')}: ${typeMulti.map((v) => t(`enum.UnitType.${v as UnitType}`)).join(', ')}`,
        onRemove: () => updateUnitMultiClear(),
      })
    }
    if (statusMulti.length > 0) {
      list.push({
        id: 'status',
        label: `${t('units.status')}: ${statusMulti.map((v) => t(`enum.UnitStatus.${v as UnitStatus}`)).join(', ')}`,
        onRemove: () => updateStatusMulti([]),
      })
    }
    if (sort) {
      const colLabel: Record<string, string> = {
        unitCode: t('units.unitCode'),
        floorNumber: t('units.floor'),
        unitType: t('units.unitType'),
        billableAreaM2: t('units.billableArea'),
        status: t('units.status'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filters, typeMulti, statusMulti, sort, t])

  const updateUnitMultiClear = () => updateTypeMulti([])

  const unitTypeOptions = UNIT_TYPES.map((value) => ({ value, label: t(`enum.UnitType.${value}`) }))
  const statusOptions = STATUSES.map((value) => ({ value, label: t(`enum.UnitStatus.${value}`) }))

  return (
    <div>
      <PageHeader
        title={t('nav.units')}
        description={t('units.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setCreating(true)}>
              {t('units.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={applyFilters} role="search">
          <TextField label={t('units.unitCode')} value={draft.unitCode} onChange={(unitCode) => setDraft({ ...draft, unitCode })} />
          <TextField label={t('units.floor')} value={draft.floor} onChange={(floor) => setDraft({ ...draft, floor })} error={floorError} inputMode="numeric" />
          <SelectField<UnitType>
            label={t('units.unitType')}
            value={draft.unitType}
            onChange={(unitType) => setDraft({ ...draft, unitType })}
            options={unitTypeOptions}
            placeholder={t('form.all')}
          />
          <SelectField<UnitStatus>
            label={t('units.status')}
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
        <QueryContent query={units} isEmpty={(data) => data.items.length === 0} empty={t('units.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 760 }}>
                  <caption>{t('units.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('units.unitCode')}
                        columnKey="unitCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.unitCode, onChange: updateUnitCode }}
                      />
                      <ColumnHeader
                        label={t('units.floor')}
                        columnKey="floorNumber"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'number', value: filters.floor, onChange: updateFloor }}
                      />
                      <ColumnHeader
                        label={t('units.unitType')}
                        columnKey="unitType"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: unitTypeOptions, selected: typeMulti, onChange: updateTypeMulti }}
                      />
                      <ColumnHeader
                        label={t('units.billableArea')}
                        columnKey="billableAreaM2"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                      />
                      <ColumnHeader
                        label={t('units.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                      <th scope="col">{t('units.version')}</th>
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((unit) => (
                      <tr key={unit.id}>
                        <th scope="row">
                          <Link to={`/units/${unit.id}`} style={{ textDecoration: 'none' }}>
                            {unit.unitCode}
                          </Link>
                        </th>
                        <td className="bm-tabular">{unit.floorNumber}</td>
                        <td>{t(`enum.UnitType.${unit.unitType}`)}</td>
                        <td className="bm-num">{formatArea(unit.billableAreaM2)}</td>
                        <td>
                          <StatusBadge status={unit.status} label={t(`enum.UnitStatus.${unit.status}`)} />
                        </td>
                        <td className="bm-tabular bm-muted">v{unit.version}</td>
                        <td className="bm-actions">
                          <Link to={`/units/${unit.id}`}>
                            {t('common.view')}
                            <span className="sr-only"> {unit.unitCode}</span>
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
      {creating && <UnitFormDialog onClose={() => setCreating(false)} onSaved={(unit) => navigate(`/units/${unit.id}`)} />}
    </div>
  )
}

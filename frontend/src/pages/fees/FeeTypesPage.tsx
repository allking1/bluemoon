import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { CALCULATION_METHODS, searchFeeTypes, type CalculationMethod, type FeeType } from '../../api/billing'
import { useIsManager } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Badge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { compareText, matchesOptions, matchesText, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { FeeTypeFormDialog } from './FeeTypeFormDialog'

type YesNo = 'true' | 'false'
type Filters = { feeCode: string; method: CalculationMethod | ''; mandatory: YesNo | ''; active: YesNo | '' }
const toBool = (value: YesNo | '') => (value === '' ? null : value === 'true')

const FEE_COMPARATORS = {
  feeCode: (a: FeeType, b: FeeType) => compareText(a.feeCode, b.feeCode),
  feeName: (a: FeeType, b: FeeType) => compareText(a.feeName, b.feeName),
  calculationMethod: (a: FeeType, b: FeeType) => compareText(a.calculationMethod, b.calculationMethod),
  unitOfMeasure: (a: FeeType, b: FeeType) => compareText(a.unitOfMeasure, b.unitOfMeasure),
}

/** Danh mục loại phí (BM-010): MANAGER cấu hình, kế toán xem để lập hóa đơn. */
export function FeeTypesPage() {
  const { t } = useTranslation()
  usePageTitle('nav.feeTypes')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ feeCode: '', method: '', mandatory: '', active: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const [sort, setSort] = useState<SortState>(null)
  const [feeNameFilter, setFeeNameFilter] = useState('')
  const [unitFilter, setUnitFilter] = useState('')
  const [methodMulti, setMethodMulti] = useState<string[]>([])
  const [flagMulti, setFlagMulti] = useState<string[]>([])

  const hasClientFilter = Boolean(feeNameFilter.trim() || unitFilter.trim() || methodMulti.length > 1 || flagMulti.length > 0)
  const serverMethod = methodMulti.length === 1 ? (methodMulti[0] as CalculationMethod) : methodMulti.length > 1 ? '' : filters.method

  const feeTypes = useHybridPagedTable<FeeType>({
    fetchPage: (p, size) =>
      searchFeeTypes({
        feeCode: filters.feeCode.trim(),
        calculationMethod: serverMethod,
        mandatory: toBool(filters.mandatory),
        active: toBool(filters.active),
        page: p,
        size,
      }),
    deps: [filters.feeCode, serverMethod, filters.mandatory, filters.active, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([feeNameFilter, unitFilter, methodMulti, flagMulti]),
    clientFilter: (ft) => {
      if (!matchesText(ft.feeName, feeNameFilter) || !matchesText(ft.unitOfMeasure, unitFilter)) return false
      if (!matchesOptions(ft.calculationMethod, methodMulti)) return false
      if (flagMulti.length === 0) return true
      const wantMandatory = flagMulti.filter((f) => f === 'mandatory' || f === 'optional')
      const wantActive = flagMulti.filter((f) => f === 'active' || f === 'inactive')
      const mOk = wantMandatory.length === 0 || wantMandatory.includes(ft.mandatory ? 'mandatory' : 'optional')
      const aOk = wantActive.length === 0 || wantActive.includes(ft.active ? 'active' : 'inactive')
      return mOk && aOk
    },
    comparators: FEE_COMPARATORS,
  })
  const yesNo = [
    { value: 'true' as const, label: t('common.yes') },
    { value: 'false' as const, label: t('common.no') },
  ]
  const methodOptions = CALCULATION_METHODS.map((value) => ({ value, label: t(`enum.CalculationMethod.${value}`) }))
  const flagOptions = [
    { value: 'mandatory', label: t('fees.mandatoryBadge') },
    { value: 'optional', label: t('fees.optionalBadge') },
    { value: 'active', label: t('fees.activeBadge') },
    { value: 'inactive', label: t('fees.inactiveBadge') },
  ]

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setMethodMulti(draft.method ? [draft.method] : [])
  }

  function updateFeeCode(feeCode: string) {
    setPage(0)
    setDraft((d) => ({ ...d, feeCode }))
    setFilters((f) => ({ ...f, feeCode }))
  }

  function updateMethodMulti(next: string[]) {
    setPage(0)
    setMethodMulti(next)
    const single = next.length === 1 ? (next[0] as CalculationMethod) : ''
    setDraft((d) => ({ ...d, method: single }))
    setFilters((f) => ({ ...f, method: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ feeCode: '', method: '', mandatory: '', active: '' })
    setFilters({ feeCode: '', method: '', mandatory: '', active: '' })
    setFeeNameFilter('')
    setUnitFilter('')
    setMethodMulti([])
    setFlagMulti([])
  }

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.feeCode.trim()) list.push({ id: 'code', label: `${t('fees.feeCode')}: ${filters.feeCode.trim()}`, onRemove: () => updateFeeCode('') })
    if (feeNameFilter.trim()) list.push({ id: 'name', label: `${t('fees.feeName')}: ${feeNameFilter.trim()}`, onRemove: () => { setPage(0); setFeeNameFilter('') } })
    if (methodMulti.length > 0) list.push({ id: 'method', label: `${t('fees.method')}: ${methodMulti.map((v) => t(`enum.CalculationMethod.${v as CalculationMethod}`)).join(', ')}`, onRemove: () => updateMethodMulti([]) })
    if (unitFilter.trim()) list.push({ id: 'unit', label: `${t('fees.unitOfMeasure')}: ${unitFilter.trim()}`, onRemove: () => { setPage(0); setUnitFilter('') } })
    if (flagMulti.length > 0) {
      const labelMap = new Map(flagOptions.map((o) => [o.value, o.label]))
      list.push({ id: 'flags', label: `${t('fees.flags')}: ${flagMulti.map((v) => labelMap.get(v) ?? v).join(', ')}`, onRemove: () => { setPage(0); setFlagMulti([]) } })
    }
    if (sort) {
      const colLabel: Record<string, string> = {
        feeCode: t('fees.feeCode'),
        feeName: t('fees.feeName'),
        calculationMethod: t('fees.method'),
        unitOfMeasure: t('fees.unitOfMeasure'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filters, feeNameFilter, methodMulti, unitFilter, flagMulti, sort, t])

  return (
    <div>
      <PageHeader
        title={t('nav.feeTypes')}
        description={t('fees.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setCreating(true)}>
              {t('fees.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={apply} role="search">
          <TextField label={t('fees.feeCode')} value={draft.feeCode} onChange={(feeCode) => setDraft({ ...draft, feeCode })} />
          <SelectField<CalculationMethod>
            label={t('fees.method')}
            value={draft.method}
            onChange={(method) => setDraft({ ...draft, method })}
            options={methodOptions}
            placeholder={t('form.all')}
          />
          <SelectField<YesNo> label={t('fees.mandatory')} value={draft.mandatory} onChange={(mandatory) => setDraft({ ...draft, mandatory })} options={yesNo} placeholder={t('form.all')} />
          <SelectField<YesNo> label={t('fees.active')} value={draft.active} onChange={(active) => setDraft({ ...draft, active })} options={yesNo} placeholder={t('form.all')} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={feeTypes} isEmpty={(data) => data.items.length === 0} empty={t('fees.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 760 }}>
                  <caption>{t('fees.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('fees.feeCode')}
                        columnKey="feeCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.feeCode, onChange: updateFeeCode }}
                      />
                      <ColumnHeader
                        label={t('fees.feeName')}
                        columnKey="feeName"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: feeNameFilter, onChange: (v) => { setPage(0); setFeeNameFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('fees.method')}
                        columnKey="calculationMethod"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: methodOptions, selected: methodMulti, onChange: updateMethodMulti }}
                      />
                      <ColumnHeader
                        label={t('fees.unitOfMeasure')}
                        columnKey="unitOfMeasure"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: unitFilter, onChange: (v) => { setPage(0); setUnitFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('fees.flags')}
                        columnKey="flags"
                        filter={{ kind: 'options', options: flagOptions, selected: flagMulti, onChange: (next) => { setPage(0); setFlagMulti(next) } }}
                      />
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((feeType) => (
                      <tr key={feeType.id}>
                        <th scope="row">
                          <Link to={`/fee-types/${feeType.id}`} style={{ textDecoration: 'none' }}>
                            {feeType.feeCode}
                          </Link>
                        </th>
                        <td>{feeType.feeName}</td>
                        <td>{t(`enum.CalculationMethod.${feeType.calculationMethod}`)}</td>
                        <td>{feeType.unitOfMeasure}</td>
                        <td>
                          <span className="bm-row">
                            {feeType.mandatory && <Badge tone="info" label={t('fees.mandatoryBadge')} />}
                            {feeType.active ? <Badge tone="success" label={t('fees.activeBadge')} /> : <Badge tone="neutral" hollow label={t('fees.inactiveBadge')} />}
                          </span>
                        </td>
                        <td className="bm-actions">
                          <Link to={`/fee-types/${feeType.id}`}>
                            {t('common.view')}
                            <span className="sr-only"> {feeType.feeCode}</span>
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
      {creating && <FeeTypeFormDialog onClose={() => setCreating(false)} onSaved={(feeType) => navigate(`/fee-types/${feeType.id}`)} />}
    </div>
  )
}

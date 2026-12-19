import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { searchUnits, UNIT_TYPES, type UnitStatus, type UnitType } from '../../api/property'
import { useIsManager } from '../../auth/useRoles'
import { StatusBadge } from '../../components/Badge'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatArea } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { integerBetween } from '../../lib/validation'
import { UnitFormDialog } from './UnitFormDialog'

const STATUSES: readonly UnitStatus[] = ['DRAFT', 'ACTIVE']

type Filters = { unitCode: string; floor: string; unitType: UnitType | ''; status: UnitStatus | '' }

export function UnitsPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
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
  const units = useQuery(
    () =>
      searchUnits({
        unitCode: filters.unitCode.trim(),
        floorNumber: filters.floor.trim() ? Number(filters.floor) : null,
        unitType: filters.unitType,
        status: filters.status,
        page,
        size: pageSize,
      }),
    [filters.unitCode, filters.floor, filters.unitType, filters.status, page, pageSize],
  )

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const error = draft.floor.trim() ? integerBetween(draft.floor, -5, 200) : null
    setFloorError(error)
    if (error) return
    setPage(0)
    setFilters(draft)
  }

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
            options={UNIT_TYPES.map((value) => ({ value, label: t(`enum.UnitType.${value}`) }))}
            placeholder={t('form.all')}
          />
          <SelectField<UnitStatus>
            label={t('units.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={STATUSES.map((value) => ({ value, label: t(`enum.UnitStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={units} isEmpty={(data) => data.items.length === 0} empty={t('units.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 760 }}>
                  <caption>{t('units.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('units.unitCode')}</th>
                      <th scope="col">{t('units.floor')}</th>
                      <th scope="col">{t('units.unitType')}</th>
                      <th scope="col" className="bm-num">
                        {t('units.billableArea')}
                      </th>
                      <th scope="col">{t('units.status')}</th>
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

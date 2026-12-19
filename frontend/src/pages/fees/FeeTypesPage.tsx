import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { CALCULATION_METHODS, searchFeeTypes, type CalculationMethod } from '../../api/billing'
import { useIsManager } from '../../auth/useRoles'
import { Badge } from '../../components/Badge'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { FeeTypeFormDialog } from './FeeTypeFormDialog'

type YesNo = 'true' | 'false'
type Filters = { feeCode: string; method: CalculationMethod | ''; mandatory: YesNo | ''; active: YesNo | '' }
const toBool = (value: YesNo | '') => (value === '' ? null : value === 'true')

/** Danh mục loại phí (BM-010): MANAGER cấu hình, kế toán xem để lập hóa đơn. */
export function FeeTypesPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.feeTypes')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ feeCode: '', method: '', mandatory: '', active: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const feeTypes = useQuery(
    () =>
      searchFeeTypes({
        feeCode: filters.feeCode.trim(),
        calculationMethod: filters.method,
        mandatory: toBool(filters.mandatory),
        active: toBool(filters.active),
        page,
        size: pageSize,
      }),
    [filters, page, pageSize],
  )
  const yesNo = [
    { value: 'true' as const, label: t('common.yes') },
    { value: 'false' as const, label: t('common.no') },
  ]

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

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
            options={CALCULATION_METHODS.map((value) => ({ value, label: t(`enum.CalculationMethod.${value}`) }))}
            placeholder={t('form.all')}
          />
          <SelectField<YesNo> label={t('fees.mandatory')} value={draft.mandatory} onChange={(mandatory) => setDraft({ ...draft, mandatory })} options={yesNo} placeholder={t('form.all')} />
          <SelectField<YesNo> label={t('fees.active')} value={draft.active} onChange={(active) => setDraft({ ...draft, active })} options={yesNo} placeholder={t('form.all')} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={feeTypes} isEmpty={(data) => data.items.length === 0} empty={t('fees.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 760 }}>
                  <caption>{t('fees.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('fees.feeCode')}</th>
                      <th scope="col">{t('fees.feeName')}</th>
                      <th scope="col">{t('fees.method')}</th>
                      <th scope="col">{t('fees.unitOfMeasure')}</th>
                      <th scope="col">{t('fees.flags')}</th>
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

import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { closeFeeRate, createFeeRate, getFeeType, listFeeRates, type FeeRate, type FeeType } from '../../api/billing'
import { UNIT_TYPES, type UnitType } from '../../api/property'
import { useIsManager } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { Badge, PeriodBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { EffectiveDateControl } from '../../components/EffectiveDateControl'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { periodState, todayIso } from '../../lib/dates'
import { normalizeDecimal } from '../../lib/decimal'
import { formatDate, formatDateTime, formatPeriod } from '../../lib/format'
import { formatUnitPrice } from '../../lib/money'
import { compareDate, compareNumber, compareText, matchesOptions, sortItems, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { after, first, hasErrors, positiveDecimal, requiredDate } from '../../lib/validation'
import { NotFoundContent } from '../NotFoundPage'
import { FeeTypeFormDialog } from './FeeTypeFormDialog'

/** Loại phí và lịch sử đơn giá theo loại căn, khoảng [validFrom, validTo) (BM-010). */
export function FeeTypeDetailPage() {
  const { feeTypeId } = useParams()
  const id = Number(feeTypeId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <FeeTypeDetail key={id} id={id} />
}

function FeeTypeDetail({ id }: { id: number }) {
  const { t } = useTranslation()
  usePageTitle('fees.detailTitle')
  const canWrite = useIsManager()
  const [editing, setEditing] = useState(false)
  const feeType = useQuery(() => getFeeType(id), [id])

  return (
    <QueryContent query={feeType}>
      {(data) => (
        <div className="bm-stack" style={{ gap: 20 }}>
          <PageHeader
            breadcrumb={
              <>
                <Link to="/fee-types">{t('nav.feeTypes')}</Link> › {data.feeCode}
              </>
            }
            title={data.feeName}
            actions={
              canWrite && (
                <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setEditing(true)}>
                  {t('common.edit')}
                </button>
              )
            }
          />
          <section className="bm-card" aria-labelledby="fee-info">
            <div className="bm-card__header">
              <h2 id="fee-info" className="bm-card__title">
                {t('fees.info')}
              </h2>
            </div>
            <dl className="bm-dl bm-card__body">
              <div>
                <dt>{t('fees.feeCode')}</dt>
                <dd className="bm-tabular">{data.feeCode}</dd>
              </div>
              <div>
                <dt>{t('fees.method')}</dt>
                <dd>{t(`enum.CalculationMethod.${data.calculationMethod}`)}</dd>
              </div>
              <div>
                <dt>{t('fees.unitOfMeasure')}</dt>
                <dd>{data.unitOfMeasure}</dd>
              </div>
              <div>
                <dt>{t('fees.flags')}</dt>
                <dd className="bm-row">
                  <Badge tone={data.mandatory ? 'info' : 'neutral'} hollow={!data.mandatory} label={data.mandatory ? t('fees.mandatoryBadge') : t('fees.optionalBadge')} />
                  {data.active ? <Badge tone="success" label={t('fees.activeBadge')} /> : <Badge tone="neutral" hollow label={t('fees.inactiveBadge')} />}
                </dd>
              </div>
              <div>
                <dt>{t('common.createdAt')}</dt>
                <dd className="bm-tabular">{formatDateTime(data.createdAt)}</dd>
              </div>
            </dl>
            <div className="bm-card__body" style={{ paddingTop: 0 }}>
              <p className="bm-hint">{t(`fees.methodHint.${data.calculationMethod}`)}</p>
            </div>
          </section>
          <RatesSection feeType={data} canWrite={canWrite} />
          {editing && <FeeTypeFormDialog feeType={data} onClose={() => setEditing(false)} onSaved={() => feeType.reload()} />}
        </div>
      )}
    </QueryContent>
  )
}

const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const

const RATE_COMPARATORS = {
  unitType: (a: FeeRate, b: FeeRate) => compareText(a.unitType, b.unitType),
  unitPrice: (a: FeeRate, b: FeeRate) => compareNumber(a.unitPrice, b.unitPrice),
  validFrom: (a: FeeRate, b: FeeRate) => compareDate(a.validFrom, b.validFrom),
}

function RatesSection({ feeType, canWrite }: { feeType: FeeType; canWrite: boolean }) {
  const { t } = useTranslation()
  const [unitType, setUnitType] = useState<UnitType | ''>('')
  const [viewAt, setViewAt] = useState('')
  const [sort, setSort] = useState<SortState>(null)
  const [unitTypeMulti, setUnitTypeMulti] = useState<string[]>([])
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const [dialog, setDialog] = useState<{ kind: 'add' } | { kind: 'close'; rate: FeeRate } | null>(null)
  const rates = useQuery(
    () => listFeeRates(feeType.id, { unitType: unitTypeMulti.length === 1 ? (unitTypeMulti[0] as UnitType) : unitTypeMulti.length > 1 ? '' : unitType, effectiveOn: viewAt || undefined }),
    [feeType.id, unitType, unitTypeMulti.join(','), viewAt],
  )
  const external = feeType.calculationMethod === 'EXTERNAL_AMOUNT'
  const unitTypeOptions = UNIT_TYPES.map((value) => ({ value, label: t(`enum.UnitType.${value}`) }))
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))

  return (
    <section className="bm-card" aria-labelledby="fee-rates">
      <div className="bm-card__header">
        <h2 id="fee-rates" className="bm-card__title">
          {t('fees.rates')}
        </h2>
        {canWrite && !external && (
          <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'add' })}>
            {t('fees.addRate')}
          </button>
        )}
      </div>
      {external ? (
        <div className="bm-card__body">
          <Alert tone="info">{t('fees.externalNoRates')}</Alert>
        </div>
      ) : (
        <>
          <div className="bm-filters">
            <SelectField<UnitType>
              label={t('units.unitType')}
              value={unitType}
              onChange={(val) => {
                setUnitType(val)
                setUnitTypeMulti(val ? [val] : [])
              }}
              options={unitTypeOptions}
              placeholder={t('form.all')}
            />
          </div>
          <EffectiveDateControl value={viewAt} onChange={setViewAt} />
          <QueryContent
            query={rates}
            isEmpty={(list) => list.length === 0}
            empty={viewAt ? t('fees.ratesEmptyAt', { date: formatDate(viewAt) }) : t('fees.ratesEmpty')}
          >
            {(list) => {
              const filtered = list.filter(
                (rate) =>
                  matchesOptions(rate.unitType, unitTypeMulti) &&
                  matchesOptions(periodState(rate.validFrom, rate.validTo, viewAt || undefined), statusFilter),
              )
              const rows = sortItems(filtered, sort, RATE_COMPARATORS)
              return (
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 720 }}>
                  <caption>{viewAt ? t('fees.ratesCaptionAt', { date: formatDate(viewAt) }) : t('fees.ratesCaption')}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('units.unitType')}
                        columnKey="unitType"
                        sortMode="text"
                        sort={sort}
                        onSort={setSort}
                        filter={{
                          kind: 'options',
                          options: unitTypeOptions,
                          selected: unitTypeMulti,
                          onChange: (next) => {
                            setUnitTypeMulti(next)
                            setUnitType(next.length === 1 ? (next[0] as UnitType) : '')
                          },
                        }}
                      />
                      <ColumnHeader
                        label={t('fees.unitPrice', { unit: feeType.unitOfMeasure })}
                        columnKey="unitPrice"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={setSort}
                      />
                      <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={setSort} />
                      <ColumnHeader
                        label={t('period.status')}
                        columnKey="status"
                        filter={{ kind: 'options', options: statusOptions, selected: statusFilter, onChange: setStatusFilter }}
                      />
                      {canWrite && (
                        <th scope="col" className="bm-actions">
                          {t('common.actions')}
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((rate) => (
                      <tr key={rate.id}>
                        <th scope="row">{t(`enum.UnitType.${rate.unitType}`)}</th>
                        <td className="bm-num">{formatUnitPrice(rate.unitPrice)}</td>
                        <td className="bm-tabular">{formatPeriod(rate.validFrom, rate.validTo)}</td>
                        <td>
                          <PeriodBadge validFrom={rate.validFrom} validTo={rate.validTo} onDate={viewAt || undefined} />
                        </td>
                        {canWrite && (
                          <td className="bm-actions">
                            {rate.validTo === null && (
                              <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'close', rate })}>
                                {t('period.close')}
                              </button>
                            )}
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              )
            }}
          </QueryContent>
        </>
      )}
      {dialog?.kind === 'add' && <AddRateDialog feeType={feeType} onClose={() => setDialog(null)} onDone={rates.reload} />}
      {dialog?.kind === 'close' && <CloseRateDialog feeType={feeType} rate={dialog.rate} onClose={() => setDialog(null)} onDone={rates.reload} />}
    </section>
  )
}

function AddRateDialog({ feeType, onClose, onDone }: { feeType: FeeType; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [unitType, setUnitType] = useState<UnitType | ''>('')
  const [price, setPrice] = useState('')
  const [validFrom, setValidFrom] = useState(todayIso())
  const [validTo, setValidTo] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  return (
    <FormDialog
      title={t('fees.addRateTitle', { code: feeType.feeCode })}
      submitLabel={t('fees.addRate')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          unitType: unitType ? null : t('validation.required'),
          price: positiveDecimal(price, 14, 4),
          validFrom: requiredDate(validFrom),
          validTo: validTo ? after(validTo, validFrom) : null,
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!unitType) return
        await createFeeRate(feeType.id, { unitType, unitPrice: normalizeDecimal(price) ?? price, validFrom, validTo: validTo || null })
      }}
    >
      <p className="bm-hint">{t('fees.rateOverlapHint')}</p>
      <div className="bm-grid-2">
        <SelectField<UnitType>
          label={t('units.unitType')}
          value={unitType}
          onChange={setUnitType}
          options={UNIT_TYPES.map((value) => ({ value, label: t(`enum.UnitType.${value}`) }))}
          placeholder={t('form.choose')}
          error={errors.unitType}
        />
        <TextField
          label={t('fees.unitPrice', { unit: feeType.unitOfMeasure })}
          value={price}
          onChange={setPrice}
          error={errors.price}
          hint={t('fees.unitPriceHint')}
          inputMode="decimal"
        />
      </div>
      <div className="bm-grid-2">
        <DateField label={t('period.startDate')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} hint={t('fees.validFromHint')} />
        <DateField label={t('period.endExclusive')} value={validTo} onChange={setValidTo} error={errors.validTo} hint={t('period.endExclusiveHint')} optional />
      </div>
    </FormDialog>
  )
}

function CloseRateDialog({ feeType, rate, onClose, onDone }: { feeType: FeeType; rate: FeeRate; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [validTo, setValidTo] = useState(todayIso())
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={t('fees.closeRateTitle')}
      submitLabel={t('period.close')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(requiredDate(validTo), after(validTo, rate.validFrom))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await closeFeeRate(feeType.id, rate.id, validTo)
      }}
    >
      <p className="bm-muted">
        {t(`enum.UnitType.${rate.unitType}`)} · {formatUnitPrice(rate.unitPrice)} · {t('period.startedOn', { date: formatDate(rate.validFrom) })}
      </p>
      <DateField label={t('period.endDate')} value={validTo} onChange={setValidTo} error={error} hint={t('fees.closeRateHint')} />
    </FormDialog>
  )
}

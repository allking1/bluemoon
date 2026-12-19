import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Person } from '../../api/identity'
import {
  assignBillingResponsibility,
  closeBillingResponsibility,
  listBillingResponsibilities,
  listOwnerships,
  type BillingResponsibility,
  type ResponsibilityType,
  type Unit,
} from '../../api/property'
import { Alert } from '../../components/Alert'
import { PeriodBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { EffectiveDateControl } from '../../components/EffectiveDateControl'
import { DateField, SelectField, TextField } from '../../components/form'
import { PersonPicker } from '../../components/pickers'
import { QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { periodState, todayIso } from '../../lib/dates'
import { formatDate, formatPeriod, formatShare } from '../../lib/format'
import { personLookup } from '../../lib/lookups'
import { compareDate, compareText, matchesOptions, matchesText, sortItems, type SortState } from '../../lib/tableSort'
import { useQuery } from '../../lib/useQuery'
import { after, blankToNull, first, hasErrors, maxLength, notFuture, required, requiredDate } from '../../lib/validation'
import { ClosePeriodDialog } from './OwnershipTab'

type Props = { unit: Unit; canWrite: boolean; onChanged: () => void }
const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const
const RESPONSIBILITY_TYPES: readonly ResponsibilityType[] = ['OWNER', 'BUILDING_TENANT']

const BILLING_COMPARATORS = {
  responsibilityType: (a: BillingResponsibility, b: BillingResponsibility) => compareText(a.responsibilityType, b.responsibilityType),
  validFrom: (a: BillingResponsibility, b: BillingResponsibility) => compareDate(a.validFrom, b.validFrom),
  evidenceRef: (a: BillingResponsibility, b: BillingResponsibility) => compareText(a.evidenceRef, b.evidenceRef),
}

/** Người chịu phí: tối đa một người mỗi ngày, OWNER gắn kỳ sở hữu, BUILDING_TENANT cần chứng từ (L-03). */
export function BillingTab({ unit, canWrite, onChanged }: Props) {
  const { t } = useTranslation()
  const [viewAt, setViewAt] = useState('')
  const [sort, setSort] = useState<SortState>(null)
  const [typeFilter, setTypeFilter] = useState<string[]>([])
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const [evidenceFilter, setEvidenceFilter] = useState('')
  const [dialog, setDialog] = useState<{ kind: 'assign' } | { kind: 'close'; item: BillingResponsibility } | null>(null)
  const responsibilities = useQuery(() => listBillingResponsibilities(unit.id, viewAt || undefined), [unit.id, viewAt])
  const writable = canWrite && unit.status === 'ACTIVE'
  const typeOptions = RESPONSIBILITY_TYPES.map((value) => ({ value, label: t(`enum.ResponsibilityType.${value}`) }))
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))
  const done = () => {
    responsibilities.reload()
    onChanged()
  }

  return (
    <section className="bm-card" aria-labelledby="billing-title">
      <div className="bm-card__header">
        <h2 id="billing-title" className="bm-card__title">
          {t('billing.title')}
        </h2>
        {writable && (
          <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'assign' })}>
            {t('billing.assign')}
          </button>
        )}
      </div>
      <EffectiveDateControl value={viewAt} onChange={setViewAt} />
      <QueryContent
        query={responsibilities}
        isEmpty={(list) => list.length === 0}
        empty={viewAt ? t('billing.emptyAt', { date: formatDate(viewAt) }) : t('billing.empty')}
      >
        {(list) => {
          const filtered = list.filter(
            (item) =>
              matchesOptions(item.responsibilityType, typeFilter) &&
              matchesOptions(periodState(item.validFrom, item.validTo, viewAt || undefined), statusFilter) &&
              matchesText(item.evidenceRef, evidenceFilter),
          )
          const rows = sortItems(filtered, sort, BILLING_COMPARATORS)
          return (
          <div className="bm-table-wrap">
            <table className="bm-table" style={{ minWidth: 820 }}>
              <caption>{viewAt ? t('billing.captionAt', { date: formatDate(viewAt) }) : t('billing.captionAll')}</caption>
              <thead>
                <tr>
                  <th scope="col">{t('billing.person')}</th>
                  <ColumnHeader
                    label={t('billing.type')}
                    columnKey="responsibilityType"
                    sortMode="text"
                    sort={sort}
                    onSort={setSort}
                    filter={{ kind: 'options', options: typeOptions, selected: typeFilter, onChange: setTypeFilter }}
                  />
                  <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={setSort} />
                  <ColumnHeader
                    label={t('period.status')}
                    columnKey="status"
                    filter={{ kind: 'options', options: statusOptions, selected: statusFilter, onChange: setStatusFilter }}
                  />
                  <ColumnHeader
                    label={t('billing.evidenceRef')}
                    columnKey="evidenceRef"
                    sortMode="text"
                    sort={sort}
                    onSort={setSort}
                    filter={{ kind: 'text', value: evidenceFilter, onChange: setEvidenceFilter }}
                  />
                  {writable && (
                    <th scope="col" className="bm-actions">
                      {t('common.actions')}
                    </th>
                  )}
                </tr>
              </thead>
              <tbody>
                {rows.map((item) => (
                  <tr key={item.id}>
                    <th scope="row">
                      <PersonName id={item.responsiblePersonId} />
                    </th>
                    <td>{t(`enum.ResponsibilityType.${item.responsibilityType}`)}</td>
                    <td className="bm-tabular">{formatPeriod(item.validFrom, item.validTo)}</td>
                    <td>
                      <PeriodBadge validFrom={item.validFrom} validTo={item.validTo} onDate={viewAt || undefined} />
                    </td>
                    <td>{item.evidenceRef ?? '—'}</td>
                    {writable && (
                      <td className="bm-actions">
                        {item.validTo === null && (
                          <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'close', item })}>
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
      {dialog?.kind === 'assign' && <AssignBillingDialog unit={unit} onClose={() => setDialog(null)} onDone={done} />}
      {dialog?.kind === 'close' && (
        <ClosePeriodDialog
          title={t('billing.closeTitle')}
          validFrom={dialog.item.validFrom}
          hint={t('billing.closeHint')}
          onClose={() => setDialog(null)}
          onDone={done}
          onSubmit={(validTo) => closeBillingResponsibility(unit.id, dialog.item.id, validTo)}
        />
      )}
    </section>
  )
}

const TYPES: readonly ResponsibilityType[] = ['OWNER', 'BUILDING_TENANT']

function AssignBillingDialog({ unit, onClose, onDone }: { unit: Unit; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [type, setType] = useState<ResponsibilityType | ''>('OWNER')
  const [ownershipId, setOwnershipId] = useState('')
  const [tenant, setTenant] = useState<Person | null>(null)
  const [validFrom, setValidFrom] = useState('')
  const [validTo, setValidTo] = useState('')
  const [evidence, setEvidence] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  // Kỳ sở hữu của căn kèm tên chủ, để chọn đại diện OWNER (ownershipId phải khớp người chịu phí).
  const owners = useQuery(async () => {
    const list = await listOwnerships(unit.id)
    const people = await Promise.all(list.map((item) => personLookup.get(item.ownerPersonId)))
    return list.map((ownership, index) => ({ ownership, name: people[index]?.fullName ?? `#${ownership.ownerPersonId}` }))
  }, [unit.id])
  const selectedOwnership = owners.data?.find((item) => String(item.ownership.id) === ownershipId)?.ownership

  return (
    <FormDialog
      title={t('billing.assignTitle', { code: unit.unitCode })}
      submitLabel={t('billing.assign')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          type: type ? null : t('validation.required'),
          ownership: type === 'OWNER' && !selectedOwnership ? t('billing.selectOwnership') : null,
          tenant: type === 'BUILDING_TENANT' && !tenant ? t('validation.selectPerson') : null,
          validFrom: first(requiredDate(validFrom), notFuture(validFrom)),
          validTo: validTo ? after(validTo, validFrom) : null,
          evidence: first(type === 'BUILDING_TENANT' ? required(evidence) : null, maxLength(evidence, 255)),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        const responsiblePersonId = type === 'OWNER' ? selectedOwnership?.ownerPersonId : tenant?.id
        if (!type || responsiblePersonId === undefined) return
        await assignBillingResponsibility(unit.id, {
          responsiblePersonId,
          responsibilityType: type,
          ownershipId: type === 'OWNER' ? (selectedOwnership?.id ?? null) : null,
          validFrom,
          validTo: validTo || null,
          evidenceRef: blankToNull(evidence),
        })
      }}
    >
      <SelectField<ResponsibilityType>
        label={t('billing.type')}
        value={type}
        onChange={setType}
        options={TYPES.map((value) => ({ value, label: t(`enum.ResponsibilityType.${value}`) }))}
        error={errors.type}
        hint={type === 'BUILDING_TENANT' ? t('billing.tenantHint') : t('billing.ownerHint')}
      />
      {type === 'OWNER' && (
        <SelectField
          label={t('billing.ownership')}
          value={ownershipId}
          onChange={setOwnershipId}
          options={(owners.data ?? []).map(({ ownership, name }) => ({
            value: String(ownership.id),
            label: `${name} · ${formatPeriod(ownership.validFrom, ownership.validTo)} · ${formatShare(ownership.sharePercentage)}`,
          }))}
          placeholder={owners.loading ? t('common.loading') : t('form.choose')}
          error={errors.ownership}
        />
      )}
      {type === 'BUILDING_TENANT' && <PersonPicker label={t('billing.tenant')} value={tenant} onChange={setTenant} error={errors.tenant} />}
      {type === 'OWNER' && owners.data?.length === 0 && <Alert tone="info">{t('billing.noOwnerships')}</Alert>}
      <div className="bm-grid-2">
        <DateField label={t('period.startDate')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} max={todayIso()} hint={t('ownership.noFutureHint')} />
        <DateField label={t('period.endExclusive')} value={validTo} onChange={setValidTo} error={errors.validTo} hint={t('period.endExclusiveHint')} optional />
      </div>
      <TextField
        label={t('billing.evidenceRef')}
        value={evidence}
        onChange={setEvidence}
        error={errors.evidence}
        optional={type !== 'BUILDING_TENANT'}
        hint={type === 'BUILDING_TENANT' ? t('billing.evidenceRequiredHint') : undefined}
      />
      <p className="bm-hint">{t('billing.onePerDayHint')}</p>
    </FormDialog>
  )
}

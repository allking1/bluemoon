import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Person } from '../../api/identity'
import { closeOwnership, listOwnerships, recordOwnership, transferOwnership, type Ownership, type Unit } from '../../api/property'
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
import { fromApiDecimal, normalizeDecimal, sumPercentHundredths } from '../../lib/decimal'
import { formatDate, formatDateTime, formatDecimal, formatPeriod, formatShare } from '../../lib/format'
import { compareDate, compareNumber, matchesOptions, sortItems, type SortState } from '../../lib/tableSort'
import { useQuery } from '../../lib/useQuery'
import { after, blankToNull, first, hasErrors, maxLength, notFuture, percentage, requiredDate } from '../../lib/validation'

type Props = { unit: Unit; canWrite: boolean; onChanged: () => void }
const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const

const OWNERSHIP_COMPARATORS = {
  sharePercentage: (a: Ownership, b: Ownership) => compareNumber(a.sharePercentage, b.sharePercentage),
  validFrom: (a: Ownership, b: Ownership) => compareDate(a.validFrom, b.validFrom),
  closedAt: (a: Ownership, b: Ownership) => compareDate(a.closedAt, b.closedAt),
}

/** Sở hữu căn theo khoảng [validFrom, validTo), hỗ trợ đồng sở hữu (property mục 3, L-02, O-06). */
export function OwnershipTab({ unit, canWrite, onChanged }: Props) {
  const { t } = useTranslation()
  const [viewAt, setViewAt] = useState('')
  const [sort, setSort] = useState<SortState>(null)
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const [dialog, setDialog] = useState<{ kind: 'record' } | { kind: 'transfer' } | { kind: 'close'; ownership: Ownership } | null>(null)
  const ownerships = useQuery(() => listOwnerships(unit.id, viewAt || undefined), [unit.id, viewAt])
  const writable = canWrite && unit.status === 'ACTIVE'
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))
  const done = () => {
    ownerships.reload()
    onChanged()
  }

  return (
    <section className="bm-card" aria-labelledby="ownership-title">
      <div className="bm-card__header">
        <h2 id="ownership-title" className="bm-card__title">
          {t('ownership.title')}
        </h2>
        {writable && (
          <div className="bm-row">
            <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog({ kind: 'record' })}>
              {t('ownership.record')}
            </button>
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'transfer' })}>
              {t('ownership.transfer')}
            </button>
          </div>
        )}
      </div>
      {canWrite && unit.status !== 'ACTIVE' && (
        <div className="bm-card__body">
          <Alert tone="info">{t('ownership.needsActive')}</Alert>
        </div>
      )}
      <EffectiveDateControl value={viewAt} onChange={setViewAt} />
      <QueryContent query={ownerships} isEmpty={(list) => list.length === 0} empty={viewAt ? t('ownership.emptyAt', { date: formatDate(viewAt) }) : t('ownership.empty')}>
        {(list) => {
          const filtered = list.filter((item) => matchesOptions(periodState(item.validFrom, item.validTo, viewAt || undefined), statusFilter))
          const rows = sortItems(filtered, sort, OWNERSHIP_COMPARATORS)
          return (
          <>
            <CurrentShareSummary ownerships={list} onDate={viewAt || todayIso()} />
            <div className="bm-table-wrap">
              <table className="bm-table" style={{ minWidth: 760 }}>
                <caption>{viewAt ? t('ownership.captionAt', { date: formatDate(viewAt) }) : t('ownership.captionAll')}</caption>
                <thead>
                  <tr>
                    <th scope="col">{t('ownership.owner')}</th>
                    <ColumnHeader label={t('ownership.share')} columnKey="sharePercentage" align="right" sortMode="number" sort={sort} onSort={setSort} />
                    <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={setSort} />
                    <ColumnHeader
                      label={t('period.status')}
                      columnKey="status"
                      filter={{ kind: 'options', options: statusOptions, selected: statusFilter, onChange: setStatusFilter }}
                    />
                    <ColumnHeader label={t('ownership.closedAt')} columnKey="closedAt" sortMode="date" sort={sort} onSort={setSort} />
                    {writable && (
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    )}
                  </tr>
                </thead>
                <tbody>
                  {rows.map((ownership) => (
                    <tr key={ownership.id}>
                      <th scope="row">
                        <PersonName id={ownership.ownerPersonId} />
                      </th>
                      <td className="bm-num">{formatShare(ownership.sharePercentage)}</td>
                      <td className="bm-tabular">{formatPeriod(ownership.validFrom, ownership.validTo)}</td>
                      <td>
                        <PeriodBadge validFrom={ownership.validFrom} validTo={ownership.validTo} onDate={viewAt || undefined} />
                      </td>
                      <td className="bm-tabular">{formatDateTime(ownership.closedAt)}</td>
                      {writable && (
                        <td className="bm-actions">
                          {ownership.validTo === null && (
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'close', ownership })}>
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
          </>
          )
        }}
      </QueryContent>
      {dialog?.kind === 'record' && <RecordOwnershipDialog unit={unit} onClose={() => setDialog(null)} onDone={done} />}
      {dialog?.kind === 'transfer' && <TransferOwnershipDialog unit={unit} onClose={() => setDialog(null)} onDone={done} />}
      {dialog?.kind === 'close' && (
        <ClosePeriodDialog
          title={t('ownership.closeTitle')}
          validFrom={dialog.ownership.validFrom}
          onClose={() => setDialog(null)}
          onDone={done}
          onSubmit={(validTo) => closeOwnership(unit.id, dialog.ownership.id, validTo)}
          hint={t('ownership.closeHint')}
        />
      )}
    </section>
  )
}

/** Tổng tỷ lệ của các chủ đang hiệu lực tại ngày đang xem; quá 100% là dữ liệu sai (L-02). */
function CurrentShareSummary({ ownerships, onDate }: { ownerships: Ownership[]; onDate: string }) {
  const { t } = useTranslation()
  const current = ownerships.filter((item) => periodState(item.validFrom, item.validTo, onDate) === 'current')
  if (current.length === 0) return null
  const known = current.map((item) => fromApiDecimal(item.sharePercentage)).filter((share): share is string => share !== null)
  const total = sumPercentHundredths(known) / 100
  return (
    <p className="bm-card__body bm-muted" style={{ paddingBottom: 0 }}>
      {t('ownership.currentSummary', { count: current.length, date: formatDate(onDate) })}
      {known.length > 0 && ` · ${t('ownership.knownShareTotal', { total: formatDecimal(total) })}`}
      {known.length < current.length && ` · ${t('ownership.someSharesUnknown')}`}
    </p>
  )
}

export function ClosePeriodDialog({
  title,
  validFrom,
  hint,
  onClose,
  onDone,
  onSubmit,
}: {
  title: string
  validFrom: string
  hint: string
  onClose: () => void
  onDone: () => void
  onSubmit: (validTo: string) => Promise<unknown>
}) {
  const { t } = useTranslation()
  const [validTo, setValidTo] = useState(todayIso())
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={title}
      submitLabel={t('period.close')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        // Đóng kỳ sở hữu/chịu phí: validFrom < validTo ≤ hôm nay (property mục 3.4, 4.4)
        const result = first(requiredDate(validTo), after(validTo, validFrom), notFuture(validTo))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await onSubmit(validTo)
      }}
    >
      <p className="bm-muted">{t('period.startedOn', { date: formatDate(validFrom) })}</p>
      <DateField label={t('period.endDate')} value={validTo} onChange={setValidTo} error={error} hint={hint} max={todayIso()} />
    </FormDialog>
  )
}

function RecordOwnershipDialog({ unit, onClose, onDone }: { unit: Unit; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [person, setPerson] = useState<Person | null>(null)
  const [share, setShare] = useState('')
  const [validFrom, setValidFrom] = useState('')
  const [validTo, setValidTo] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={t('ownership.recordTitle', { code: unit.unitCode })}
      submitLabel={t('ownership.record')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          person: person ? null : t('validation.selectPerson'),
          share: share.trim() ? percentage(share) : null,
          validFrom: first(requiredDate(validFrom), notFuture(validFrom)),
          validTo: validTo ? after(validTo, validFrom) : null,
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!person) return
        await recordOwnership(unit.id, {
          ownerPersonId: person.id,
          sharePercentage: share.trim() ? normalizeDecimal(share) : null,
          validFrom,
          validTo: validTo || null,
        })
      }}
    >
      <PersonPicker label={t('ownership.owner')} value={person} onChange={setPerson} error={errors.person} />
      <TextField label={t('ownership.share')} value={share} onChange={setShare} error={errors.share} hint={t('ownership.shareHint')} inputMode="decimal" optional />
      <div className="bm-grid-2">
        <DateField label={t('period.startDate')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} max={todayIso()} hint={t('ownership.noFutureHint')} />
        <DateField label={t('period.endExclusive')} value={validTo} onChange={setValidTo} error={errors.validTo} hint={t('period.endExclusiveHint')} optional />
      </div>
    </FormDialog>
  )
}

type OwnerRow = { key: number; person: Person | null; share: string }

/**
 * Chuyển nhượng trong một transaction: đóng mọi kỳ sở hữu và kỳ chịu phí đang hiệu lực tại ngày chuyển,
 * mở kỳ sở hữu mới từ ngày đó (property mục 3.5). Hộp thoại hiện trước hệ quả để tránh nhập nhầm.
 */
function TransferOwnershipDialog({ unit, onClose, onDone }: { unit: Unit; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [transferDate, setTransferDate] = useState(todayIso())
  const [rows, setRows] = useState<OwnerRow[]>([{ key: 1, person: null, share: '' }])
  const [billingPersonId, setBillingPersonId] = useState('')
  const [evidence, setEvidence] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const [rowErrors, setRowErrors] = useState<Record<number, { person?: string | null; share?: string | null }>>({})
  const currentAtDate = useQuery(
    () => (transferDate ? listOwnerships(unit.id, transferDate) : Promise.resolve([])),
    [unit.id, transferDate],
  )

  const shares = rows.map((row) => (row.share.trim() ? normalizeDecimal(row.share) : null))
  const totalHundredths = sumPercentHundredths(shares.filter((share): share is string => share !== null))
  const chosen = rows.filter((row) => row.person !== null)
  const updateRow = (key: number, patch: Partial<OwnerRow>) =>
    setRows((current) => current.map((row) => (row.key === key ? { ...row, ...patch } : row)))

  return (
    <FormDialog
      wide
      title={t('ownership.transferTitle', { code: unit.unitCode })}
      submitLabel={t('ownership.transfer')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const seen = new Set<number>()
        const nextRowErrors: typeof rowErrors = {}
        rows.forEach((row) => {
          const personError = !row.person
            ? t('validation.selectPerson')
            : seen.has(row.person.id)
              ? t('ownership.duplicateOwner')
              : null
          if (row.person) seen.add(row.person.id)
          nextRowErrors[row.key] = { person: personError, share: row.share.trim() ? percentage(row.share) : null }
        })
        const result = {
          transferDate: first(requiredDate(transferDate), notFuture(transferDate)),
          total: totalHundredths > 10000 ? t('ownership.shareOver100') : null,
          evidence: maxLength(evidence, 255),
        }
        setRowErrors(nextRowErrors)
        setErrors(result)
        return !hasErrors(result) && Object.values(nextRowErrors).every((entry) => !entry.person && !entry.share)
      }}
      onSubmit={async () => {
        await transferOwnership(unit.id, {
          transferDate,
          newOwners: rows.map((row, index) => ({ ownerPersonId: row.person!.id, sharePercentage: shares[index] })),
          billingResponsiblePersonId: billingPersonId ? Number(billingPersonId) : null,
          billingEvidenceRef: billingPersonId ? blankToNull(evidence) : null,
        })
      }}
    >
      <DateField
        label={t('ownership.transferDate')}
        value={transferDate}
        onChange={setTransferDate}
        error={errors.transferDate}
        max={todayIso()}
        hint={t('ownership.transferDateHint')}
      />
      <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="bm-label" style={{ marginBottom: 6 }}>
          {t('ownership.newOwners')}
        </legend>
        <p className="bm-hint">{t('ownership.newOwnersHint')}</p>
        {rows.map((row, index) => (
          <div key={row.key} className="bm-owner-row">
            <PersonPicker
              label={t('ownership.ownerNumber', { number: index + 1 })}
              value={row.person}
              onChange={(person) => updateRow(row.key, { person })}
              error={rowErrors[row.key]?.person}
            />
            <TextField
              label={t('ownership.share')}
              value={row.share}
              onChange={(share) => updateRow(row.key, { share })}
              error={rowErrors[row.key]?.share}
              inputMode="decimal"
              optional
            />
            <button
              type="button"
              className="bm-icon-btn"
              aria-label={t('ownership.removeOwner', { number: index + 1 })}
              disabled={rows.length === 1}
              onClick={() => setRows((current) => current.filter((item) => item.key !== row.key))}
            >
              ×
            </button>
          </div>
        ))}
        <div>
          <button
            type="button"
            className="bm-btn bm-btn--secondary bm-btn--small"
            onClick={() => setRows((current) => [...current, { key: Math.max(...current.map((item) => item.key)) + 1, person: null, share: '' }])}
          >
            {t('ownership.addOwner')}
          </button>
        </div>
        <p className={errors.total ? 'bm-field-error' : 'bm-hint'} role="status">
          {errors.total ?? t('ownership.shareTotal', { total: formatDecimal(totalHundredths / 100) })}
        </p>
      </fieldset>
      <SelectField
        label={t('ownership.billingRepresentative')}
        value={billingPersonId}
        onChange={setBillingPersonId}
        options={chosen.map((row) => ({ value: String(row.person!.id), label: row.person!.fullName }))}
        placeholder={t('ownership.noRepresentative')}
        hint={t('ownership.billingRepresentativeHint')}
        optional
      />
      {billingPersonId && (
        <TextField label={t('billing.evidenceRef')} value={evidence} onChange={setEvidence} error={errors.evidence} optional />
      )}
      <Alert tone="info">
        {t('ownership.transferPreview', {
          date: formatDate(transferDate || todayIso()),
          closing: currentAtDate.data?.length ?? 0,
          opening: rows.length,
        })}{' '}
        {billingPersonId ? t('ownership.previewWithBilling') : t('ownership.previewWithoutBilling')}
      </Alert>
    </FormDialog>
  )
}

import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { getMe } from '../../api/identity'
import {
  approveParkingCard, cancelParkingCard, changeParkingCardAccess, issueParkingCard,
  listMyParkingCards, listParkingCardAccessHistory, listParkingCards,
  PARKING_STATUSES, rejectParkingCard, requestParkingCard, revokeParkingCard, VEHICLE_TYPES,
  type ParkingCard, type ParkingStatus, type VehicleType,
} from '../../api/parkingCards'
import type { Household } from '../../api/residency'
import { useIsAccountant, useIsManager } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Badge, StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { Dialog, FormDialog } from '../../components/Dialog'
import { DateField, SelectField, TextAreaField, TextField } from '../../components/form'
import { HouseholdPicker } from '../../components/pickers'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { todayIso } from '../../lib/dates'
import { HouseholdRef } from '../../components/refs'
import { formatDate, formatDateTime } from '../../lib/format'
import { usePageSize } from '../../lib/pageSize'
import {
  compareDate,
  compareRank,
  compareText,
  matchesDateRange,
  matchesOptions,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { useHybridPagedTable } from '../../lib/useTableData'

type Action = 'request' | 'issue' | 'approve' | 'reject' | 'revoke' | 'cancelRequest' | 'suspend' | 'resume'
type CardAction = Exclude<Action, 'request' | 'issue'>
type Filters = { licensePlate: string; cardNumber: string }
const initialFilters: Filters = { licensePlate: '', cardNumber: '' }
const stripPlateSeparators = (plate: string) => plate.replace(/[\s.-]+/g, '')

const PARKING_COMPARATORS = {
  licensePlate: (a: ParkingCard, b: ParkingCard) => compareText(a.licensePlate, b.licensePlate),
  vehicleType: (a: ParkingCard, b: ParkingCard) => compareText(a.vehicleType, b.vehicleType),
  cardNumber: (a: ParkingCard, b: ParkingCard) => compareText(a.cardNumber, b.cardNumber),
  status: (a: ParkingCard, b: ParkingCard) => compareRank(PARKING_STATUSES)(a.status, b.status),
  validFrom: (a: ParkingCard, b: ParkingCard) => compareDate(a.validFrom, b.validFrom),
}

export function ParkingCardsPage({ resident = false }: { resident?: boolean }) {
  usePageTitle(resident ? 'parking.mine' : 'parking.title')
  return <ParkingCardsPanel resident={resident} />
}

export function ParkingCardsPanel({
  resident = false, householdId, canIssue = true,
}: { resident?: boolean; householdId?: number; canIssue?: boolean }) {
  const { t } = useTranslation()
  const manager = useIsManager()
  const accountant = useIsAccountant()
  const today = todayIso()
  const showHousehold = !resident && householdId === undefined
  const [filters, setFilters] = useState<Filters>(initialFilters)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<{ action: Action; card?: ParkingCard } | null>(null)
  const [details, setDetails] = useState<ParkingCard | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [vehicleMulti, setVehicleMulti] = useState<string[]>([])
  const [validRange, setValidRange] = useState<DateRange>({ from: '', to: '' })

  const me = useQuery(() => (resident ? getMe() : Promise.resolve(null)), [resident])
  const accountId = me.data?.accountId ?? null

  const hasClientFilter = resident && Boolean(
    filters.licensePlate || filters.cardNumber || statusMulti.length || vehicleMulti.length || validRange.from || validRange.to,
  )
  const filterKey = JSON.stringify([filters.licensePlate, filters.cardNumber, statusMulti, vehicleMulti, validRange])

  const cards = useHybridPagedTable<ParkingCard>({
    fetchPage: (p, size) => resident
      ? listMyParkingCards(p, size)
      : listParkingCards({
        page: p,
        size,
        householdId,
        statuses: statusMulti as ParkingStatus[],
        vehicleTypes: vehicleMulti as VehicleType[],
        validFromFrom: validRange.from,
        validFromTo: validRange.to,
        licensePlate: filters.licensePlate,
        cardNumber: filters.cardNumber,
      }),
    deps: [resident, householdId, resident ? null : filterKey],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: filterKey,
    clientFilter: (card) =>
      matchesText(stripPlateSeparators(card.licensePlate), stripPlateSeparators(filters.licensePlate)) &&
      matchesText(card.cardNumber, filters.cardNumber) &&
      matchesOptions(card.status, statusMulti) &&
      matchesOptions(card.vehicleType, vehicleMulti) &&
      matchesDateRange(card.validFrom, validRange),
    comparators: PARKING_COMPARATORS,
  })

  function updatePlate(licensePlate: string) {
    setPage(0)
    setFilters((f) => ({ ...f, licensePlate: licensePlate.trim() }))
  }

  function updateCardNumber(cardNumber: string) {
    setPage(0)
    setFilters((f) => ({ ...f, cardNumber: cardNumber.trim() }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
  }

  function updateVehicleMulti(next: string[]) {
    setPage(0)
    setVehicleMulti(next)
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setFilters(initialFilters)
    setStatusMulti([])
    setVehicleMulti([])
    setValidRange({ from: '', to: '' })
  }

  const statusOptions = PARKING_STATUSES.map((value) => ({ value, label: t(`parking.states.${value}`) }))
  const vehicleOptions = VEHICLE_TYPES.map((value) => ({ value, label: t(`parking.vehicles.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.licensePlate) list.push({ id: 'plate', label: `${t('parking.plate')}: ${filters.licensePlate}`, onRemove: () => updatePlate('') })
    if (vehicleMulti.length > 0) list.push({ id: 'vehicle', label: `${t('parking.vehicleType')}: ${vehicleMulti.map((v) => t(`parking.vehicles.${v as VehicleType}`)).join(', ')}`, onRemove: () => updateVehicleMulti([]) })
    if (filters.cardNumber) list.push({ id: 'number', label: `${t('parking.number')}: ${filters.cardNumber}`, onRemove: () => updateCardNumber('') })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('parking.status')}: ${statusMulti.map((v) => t(`parking.states.${v as ParkingStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (validRange.from || validRange.to) list.push({ id: 'valid', label: `${t('parking.period')}: ${validRange.from || '…'} – ${validRange.to || '…'}`, onRemove: () => { setPage(0); setValidRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        licensePlate: t('parking.plate'),
        vehicleType: t('parking.vehicleType'),
        cardNumber: t('parking.number'),
        status: t('parking.status'),
        validFrom: t('parking.period'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, vehicleMulti, statusMulti, validRange, sort, t])

  const createAction = resident ? 'request' : 'issue'
  const createButton = (resident || (manager && canIssue)) && (
    <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ action: createAction })}>
      {t(`parking.${createAction}`)}
    </button>
  )

  function availableActions(card: ParkingCard): CardAction[] {
    if (resident) {
      return card.status === 'PENDING' && card.requestedByAccountId === accountId ? ['cancelRequest'] : []
    }
    if (card.status === 'SUSPENDED') {
      const actions: CardAction[] = []
      if (accountant) actions.push('resume')
      if (manager) actions.push('revoke')
      return actions
    }
    if (!manager) return []
    if (card.status === 'PENDING') return ['approve', 'reject']
    if (card.status === 'ACTIVE') return card.validFrom && card.validFrom <= today ? ['suspend', 'revoke'] : ['revoke']
    return []
  }

  const statusColumn = (
    <ColumnHeader
      label={t('parking.status')}
      columnKey="status"
      sortMode="status"
      sort={sort}
      onSort={(next) => { setPage(0); setSort(next) }}
      filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
    />
  )

  return (
    <div className="bm-stack">
      {householdId === undefined
        ? <PageHeader title={t(resident ? 'parking.mine' : 'parking.title')} actions={createButton} />
        : createButton && <div className="bm-row">{createButton}</div>}
      <section className="bm-card">
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent
          query={cards}
          isEmpty={(result) => result.items.length === 0 && (chips.length === 0 || Boolean(cards.hasMorePagesWhenEmpty))}
          empty={t('parking.empty')}
        >
          {(result) => (
            <>
              <div className="bm-table-wrap">
                <table className={resident ? 'bm-table bm-parking-table--resident' : 'bm-table'}>
                  <thead><tr>
                    <ColumnHeader
                      label={t('parking.plate')}
                      columnKey="licensePlate"
                      sortMode="text"
                      sort={sort}
                      onSort={(next) => { setPage(0); setSort(next) }}
                      filter={{ kind: 'text', value: filters.licensePlate, onChange: updatePlate }}
                    />
                    {resident && statusColumn}
                    {showHousehold && <th scope="col">{t('parking.household')}</th>}
                    <ColumnHeader
                      label={t('parking.vehicleType')}
                      columnKey="vehicleType"
                      sortMode="text"
                      sort={sort}
                      onSort={(next) => { setPage(0); setSort(next) }}
                      filter={{ kind: 'options', options: vehicleOptions, selected: vehicleMulti, onChange: updateVehicleMulti }}
                    />
                    <ColumnHeader
                      label={t('parking.number')}
                      columnKey="cardNumber"
                      sortMode="text"
                      sort={sort}
                      onSort={(next) => { setPage(0); setSort(next) }}
                      filter={{ kind: 'text', value: filters.cardNumber, onChange: updateCardNumber }}
                    />
                    {!resident && statusColumn}
                    <ColumnHeader
                      label={t('parking.period')}
                      columnKey="validFrom"
                      sortMode="date"
                      sort={sort}
                      onSort={(next) => { setPage(0); setSort(next) }}
                      filter={{ kind: 'dateRange', from: validRange.from, to: validRange.to, onChange: (from, to) => { setPage(0); setValidRange({ from, to }) } }}
                    />
                    <th scope="col">{t('common.actions')}</th>
                  </tr></thead>
                  <tbody>
                    {result.items.length === 0 && !cards.hasMorePagesWhenEmpty && (
                      <tr>
                        <td colSpan={showHousehold ? 7 : 6} className="bm-empty">
                          {t('table.noResults')}
                        </td>
                      </tr>
                    )}
                    {result.items.map((card) => {
                      const statusCell = (
                        <td>
                          <ParkingCardStatusBadge card={card} today={today} />
                        </td>
                      )
                      return (
                        <tr key={card.cardId}>
                          <th scope="row">{card.licensePlate}
                            {card.vehicleDescription && <div className="bm-muted">{card.vehicleDescription}</div>}
                          </th>
                          {resident && statusCell}
                          {showHousehold && <td><HouseholdRef id={card.householdId} fallback={`#${card.householdId}`} /></td>}
                          <td>{t(`parking.vehicles.${card.vehicleType}`)}</td>
                          <td>{card.cardNumber ?? '—'}</td>
                          {!resident && statusCell}
                          <td>{card.validFrom ? `${formatDate(card.validFrom)} – ${card.validTo ? formatDate(card.validTo) : t('period.present')}` : '—'}</td>
                          <td>
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setDetails(card)}>
                              {t('common.view')}
                            </button>
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
              <Pagination data={result} onPage={setPage} />
            </>
          )}
        </QueryContent>
      </section>
      {details && (
        <ParkingCardDetails
          card={details}
          staff={!resident}
          actions={availableActions(details)}
          onAction={(action) => setDialog({ action, card: details })}
          onClose={() => setDetails(null)}
        />
      )}
      {dialog && (
        <ParkingCardDialog
          {...dialog}
          householdId={householdId}
          onClose={() => setDialog(null)}
          onDone={() => {
            setDetails(null)
            cards.reload()
          }}
        />
      )}
    </div>
  )
}

function ParkingCardStatusBadge({ card, today }: { card: ParkingCard; today: string }) {
  const { t } = useTranslation()
  if (card.status === 'ACTIVE' && card.validFrom && card.validFrom > today) {
    return <>
      <Badge tone="info" hollow label={t('parking.activationScheduled')} />
      <div className="bm-muted">{t('parking.startsOn', { date: formatDate(card.validFrom) })}</div>
    </>
  }
  return <StatusBadge status={card.status} label={t(`parking.states.${card.status}`)} />
}

function ParkingCardDetails({ card, staff, actions, onAction, onClose }: {
  card: ParkingCard
  staff: boolean
  actions: CardAction[]
  onAction: (action: CardAction) => void
  onClose: () => void
}) {
  const { t } = useTranslation()
  const today = todayIso()
  return (
    <Dialog title={t('parking.details')} onClose={onClose}>
      <div className="bm-dialog__body bm-stack">
        <dl className="bm-dl">
          <div><dt>{t('parking.plate')}</dt><dd>{card.licensePlate}</dd></div>
          <div><dt>{t('parking.number')}</dt><dd>{card.cardNumber ?? '—'}</dd></div>
          {card.reviewReason && <div><dt>{t('parking.reviewReason')}</dt><dd>{card.reviewReason}</dd></div>}
          {card.revokeReason && <div><dt>{t('parking.revokeReason')}</dt><dd>{card.revokeReason}</dd></div>}
        </dl>
        {staff && <ParkingCardAccessHistory cardId={card.cardId} />}
        {actions.length > 0 && (
          <div className="bm-dialog__actions">
            {actions.map((action) => (
              <button key={action} type="button" className="bm-btn bm-btn--secondary" onClick={() => onAction(action)}>
                {action === 'revoke' && card.validFrom && card.validFrom > today
                  ? t('parking.cancelUpcoming')
                  : t(`parking.${action}`)}
              </button>
            ))}
          </div>
        )}
      </div>
    </Dialog>
  )
}

function ParkingCardAccessHistory({ cardId }: { cardId: number }) {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const size = usePageSize()
  const history = useQuery(() => listParkingCardAccessHistory(cardId, page, size), [cardId, page, size])
  return (
    <section>
      <h3>{t('parking.accessHistory')}</h3>
      <QueryContent query={history} isEmpty={(result) => result.items.length === 0} empty={t('parking.noAccessChanges')}>
        {(result) => (
          <>
            <ul>
              {result.items.map((change) => (
                <li key={change.changeId}>
                  <strong>{t(change.suspended ? 'parking.states.SUSPENDED' : 'parking.resumed')}</strong>
                  <div>
                    {formatDateTime(change.recordedAt)} · {change.actorFullName?.trim()
                      || t(change.suspended ? 'enum.RoleCode.MANAGER' : 'enum.RoleCode.ACCOUNTANT')}
                  </div>
                  <div>{change.reason}</div>
                </li>
              ))}
            </ul>
            <Pagination data={result} onPage={setPage} />
          </>
        )}
      </QueryContent>
    </section>
  )
}

function ParkingCardDialog({
  action, card, householdId, onClose, onDone,
}: { action: Action; card?: ParkingCard; householdId?: number; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [household, setHousehold] = useState<Household | null>(null)
  const [vehicleType, setVehicleType] = useState<VehicleType | ''>('')
  const [licensePlate, setLicensePlate] = useState('')
  const [vehicleDescription, setDescription] = useState('')
  const [cardNumber, setCardNumber] = useState('')
  const [date, setDate] = useState('')
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const vehicle = action === 'request' || action === 'issue'
  const number = action === 'approve' || action === 'issue'
  const needsReason = action === 'reject' || action === 'revoke' || action === 'suspend' || action === 'resume'
  const today = todayIso()
  const revoking = action === 'revoke'
  const cancelsFutureCard = revoking && !!card?.validFrom && card.validFrom > today
  const actionLabel = cancelsFutureCard ? t('parking.cancelUpcoming') : t(`parking.${action}`)
  const chosenHousehold = householdId ?? household?.householdId

  return (
    <FormDialog title={actionLabel} submitLabel={actionLabel} onClose={onClose} onDone={onDone}
      tone={action !== 'resume' && (needsReason || action === 'cancelRequest') ? 'danger' : 'primary'}
      validate={() => {
        const next = {
          household: action === 'issue' && !chosenHousehold ? t('validation.selectHousehold') : null,
          vehicleType: vehicle && !vehicleType ? t('validation.required') : null,
          plate: vehicle && !licensePlate.trim() ? t('validation.required') : null,
          number: number && !cardNumber.trim() ? t('validation.required') : null,
          reason: needsReason && !reason.trim() ? t('validation.required') : null,
          date: revoking && !cancelsFutureCard && date && (date > today || (!!card?.validFrom && date < card.validFrom))
            ? t('error.PARKING_CARD_INVALID_END') : null,
        }
        setErrors(next)
        return Object.values(next).every((value) => value === null)
      }}
      onSubmit={async () => {
        const vehicleInput = { vehicleType: vehicleType as VehicleType, licensePlate, vehicleDescription: vehicleDescription.trim() || null }
        const cardInput = { cardNumber, validFrom: date || null }
        if (action === 'request') await requestParkingCard(vehicleInput)
        if (action === 'issue' && chosenHousehold) await issueParkingCard(chosenHousehold, { ...vehicleInput, ...cardInput })
        if (action === 'approve' && card) await approveParkingCard(card.cardId, { ...cardInput, reviewReason: reason.trim() || null })
        if (action === 'reject' && card) await rejectParkingCard(card.cardId, reason)
        if (action === 'revoke' && card) await revokeParkingCard(card.cardId, reason, cancelsFutureCard ? null : date || null)
        if (action === 'cancelRequest' && card) await cancelParkingCard(card.cardId)
        if ((action === 'suspend' || action === 'resume') && card) {
          await changeParkingCardAccess(card.cardId, action, reason.trim())
        }
      }}>
      {card && <p>{card.licensePlate}</p>}
      {action === 'issue' && householdId === undefined && <HouseholdPicker label={t('parking.household')}
        error={errors.household} value={household} onChange={setHousehold} />}
      {vehicle && <>
        <SelectField<VehicleType> label={t('parking.vehicleType')} value={vehicleType} onChange={setVehicleType}
          options={VEHICLE_TYPES.map((value) => ({ value, label: t(`parking.vehicles.${value}`) }))}
          placeholder={t('form.choose')} error={errors.vehicleType} />
        <TextField label={t('parking.plate')} value={licensePlate} onChange={setLicensePlate} maxLength={32} error={errors.plate} />
        <TextField label={t('parking.description')} value={vehicleDescription} onChange={setDescription} maxLength={200} optional />
      </>}
      {number && <TextField label={t('parking.number')} value={cardNumber} onChange={setCardNumber} maxLength={40} error={errors.number} />}
      {(number || (revoking && !cancelsFutureCard)) && <DateField
        label={t(revoking ? 'parking.validTo' : 'parking.validFrom')}
        value={date} onChange={setDate} optional min={revoking ? card?.validFrom ?? undefined : undefined}
        max={revoking ? today : undefined} error={errors.date}
        hint={t(revoking ? 'parking.revokeDateHint' : 'parking.dateDefault')} />}
      {cancelsFutureCard && <p className="bm-hint">{t('parking.cancelUpcomingHint')}</p>}
      {action === 'suspend' && <p className="bm-hint">{t('parking.suspendHint')}</p>}
      {action === 'resume' && <p className="bm-hint">{t('parking.resumeHint')}</p>}
      {(needsReason || action === 'approve') && <TextAreaField label={t('parking.reason')} value={reason}
        onChange={setReason} maxLength={255} error={errors.reason} optional={!needsReason} />}
    </FormDialog>
  )
}

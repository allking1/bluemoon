import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fetchAllPages } from '../../api/page'
import type { Person } from '../../api/identity'
import { addMember, cancelLeave, leaveMember, listMemberships, transferHead, type Household, type MemberRole, type Membership } from '../../api/residency'
import { PeriodBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { DateField, SelectField, TextField } from '../../components/form'
import { Pagination } from '../../components/Pagination'
import { PersonPicker } from '../../components/pickers'
import { ErrorState, QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { isFuture, periodState, todayIso } from '../../lib/dates'
import { formatDate, formatPeriod } from '../../lib/format'
import { personLookup } from '../../lib/lookups'
import { compareDate, compareText, matchesOptions, matchesText, type SortState } from '../../lib/tableSort'
import { useHybridPagedTable } from '../../lib/useTableData'
import { useQuery } from '../../lib/useQuery'
import { after, blankToNull, first, hasErrors, maxLength, requiredDate } from '../../lib/validation'

type Props = { household: Household; writable: boolean; onChanged: () => void }
type Dialog = { kind: 'add' } | { kind: 'headTransfer' } | { kind: 'leave'; membership: Membership } | { kind: 'cancelLeave'; membership: Membership }
const ROLES: readonly MemberRole[] = ['HEAD', 'MEMBER']
const PERIOD_STATES = ['current', 'scheduled', 'ended'] as const

const MEMBER_COMPARATORS = {
  role: (a: Membership, b: Membership) => compareText(a.role, b.role),
  relationshipToHead: (a: Membership, b: Membership) => compareText(a.relationshipToHead, b.relationshipToHead),
  validFrom: (a: Membership, b: Membership) => compareDate(a.validFrom, b.validFrom),
}

/** Thành viên hộ: một chủ hộ đang mở, thành viên có thể rời hoặc lên lịch rời (BM-008). */
export function MembersTab({ household, writable, onChanged }: Props) {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [roleFilter, setRoleFilter] = useState<string[]>([])
  const [relFilter, setRelFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState<string[]>([])
  const hasClientFilter = roleFilter.length > 0 || Boolean(relFilter.trim()) || statusFilter.length > 0
  const memberships = useHybridPagedTable<Membership>({
    fetchPage: (page, size) => listMemberships(household.householdId, page, size),
    deps: [household.householdId],
    page,
    sort,
    maxClientRecords: Number.POSITIVE_INFINITY,
    hasClientFilter,
    clientFilterKey: JSON.stringify([roleFilter, relFilter, statusFilter]),
    clientFilter: (item) => matchesOptions(item.role, roleFilter) &&
      matchesText(item.relationshipToHead, relFilter) &&
      matchesOptions(periodState(item.validFrom, item.validTo), statusFilter),
    comparators: MEMBER_COMPARATORS,
  })
  const actionMembers = useQuery(async () => writable
    ? (await fetchAllPages((page, size) =>
      listMemberships(household.householdId, page, size), Number.POSITIVE_INFINITY)).items
    : [], [household.householdId, writable])
  const openMembers = actionMembers.data?.filter((item) => item.role === 'MEMBER' && item.validTo === null) ?? []
  const roleOptions = ROLES.map((value) => ({ value, label: t(`enum.MemberRole.${value}`) }))
  const statusOptions = PERIOD_STATES.map((value) => ({ value, label: t(`period.${value}`) }))

  function updateSort(next: SortState) {
    setPage(0)
    setSort(next)
  }

  return (
    <section className="bm-card" aria-labelledby="members-title">
      <div className="bm-card__header">
        <h2 id="members-title" className="bm-card__title">
          {t('members.title')}
        </h2>
        {writable && (
          <div className="bm-row">
            <button type="button" className="bm-btn bm-btn--secondary"
              disabled={actionMembers.loading || Boolean(actionMembers.error) || openMembers.length === 0}
              onClick={() => setDialog({ kind: 'headTransfer' })}>
              {t('members.headTransfer')}
            </button>
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog({ kind: 'add' })}>
              {t('members.add')}
            </button>
          </div>
        )}
      </div>
      {writable && Boolean(actionMembers.error) &&
        <ErrorState error={actionMembers.error} onRetry={actionMembers.reload} />}
      <QueryContent query={memberships} isEmpty={(data) => data.items.length === 0 && !hasClientFilter} empty={t('members.empty')}>
        {(data) => (
          <>
            <div className="bm-table-wrap">
              <table className="bm-table" style={{ minWidth: 760 }}>
                <thead>
                  <tr>
                    <th scope="col">{t('members.person')}</th>
                    <ColumnHeader
                      label={t('members.role')}
                      columnKey="role"
                      sortMode="text"
                      sort={sort}
                      onSort={updateSort}
                      filter={{ kind: 'options', options: roleOptions, selected: roleFilter,
                        onChange: (next) => { setPage(0); setRoleFilter(next) } }}
                    />
                    <ColumnHeader
                      label={t('members.relationship')}
                      columnKey="relationshipToHead"
                      sortMode="text"
                      sort={sort}
                      onSort={updateSort}
                      filter={{ kind: 'text', value: relFilter, onChange: (next) => { setPage(0); setRelFilter(next) } }}
                    />
                    <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={updateSort} />
                    <ColumnHeader
                      label={t('period.status')}
                      columnKey="status"
                      filter={{ kind: 'options', options: statusOptions, selected: statusFilter,
                        onChange: (next) => { setPage(0); setStatusFilter(next) } }}
                    />
                    {writable && (
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    )}
                  </tr>
                </thead>
                <tbody>
                  {data.items.length === 0 && <tr><td colSpan={writable ? 6 : 5}>{t('table.noResults')}</td></tr>}
                  {data.items.map((membership) => (
                    <tr key={membership.membershipId}>
                      <th scope="row">
                        <PersonName id={membership.personId} />
                      </th>
                      <td>{t(`enum.MemberRole.${membership.role}`)}</td>
                      <td>{membership.relationshipToHead ?? '—'}</td>
                      <td className="bm-tabular">{formatPeriod(membership.validFrom, membership.validTo)}</td>
                      <td>
                        <PeriodBadge validFrom={membership.validFrom} validTo={membership.validTo} />
                      </td>
                      {writable && (
                        <td className="bm-actions">
                          {membership.role === 'MEMBER' && membership.validTo === null && (
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'leave', membership })}>
                              {t('members.leave')}
                            </button>
                          )}
                          {/* Lịch rời chưa tới ngày thì hủy được (BM-008d). */}
                          {membership.role === 'MEMBER' && membership.validTo !== null && isFuture(membership.validTo) && (
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setDialog({ kind: 'cancelLeave', membership })}>
                              {t('members.cancelLeave')}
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
      {writable && <p className="bm-card__body bm-hint">{t('members.headCannotLeave')}</p>}

      {dialog?.kind === 'add' && <AddMemberDialog household={household} onClose={() => setDialog(null)} onDone={onChanged} />}
      {dialog?.kind === 'headTransfer' && (
        <HeadTransferDialog household={household} members={openMembers} onClose={() => setDialog(null)} onDone={onChanged} />
      )}
      {dialog?.kind === 'leave' && (
        <LeaveDialog householdId={household.householdId} membership={dialog.membership} onClose={() => setDialog(null)} onDone={onChanged} />
      )}
      {dialog?.kind === 'cancelLeave' && (
        <FormDialog
          title={t('members.cancelLeaveTitle')}
          submitLabel={t('members.cancelLeave')}
          tone="danger"
          onClose={() => setDialog(null)}
          onDone={onChanged}
          onSubmit={async () => {
            await cancelLeave(household.householdId, dialog.membership.membershipId)
          }}
        >
          <p>{t('members.cancelLeaveEffect', { date: formatDate(dialog.membership.validTo) })}</p>
        </FormDialog>
      )}
    </section>
  )
}

function AddMemberDialog({ household, onClose, onDone }: { household: Household; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [person, setPerson] = useState<Person | null>(null)
  const [validFrom, setValidFrom] = useState(todayIso())
  const [relationship, setRelationship] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  return (
    <FormDialog
      title={t('members.addTitle', { code: household.householdCode })}
      submitLabel={t('members.add')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          person: person ? null : t('validation.selectPerson'),
          validFrom: requiredDate(validFrom),
          relationship: maxLength(relationship, 100),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!person) return
        await addMember(household.householdId, { personId: person.id, validFrom, relationshipToHead: blankToNull(relationship) })
      }}
    >
      <PersonPicker label={t('members.person')} value={person} onChange={setPerson} error={errors.person} />
      <TextField label={t('members.relationship')} value={relationship} onChange={setRelationship} error={errors.relationship} hint={t('members.relationshipHint')} optional />
      <DateField label={t('members.joinDate')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} hint={t('members.joinDateHint')} />
    </FormDialog>
  )
}

function LeaveDialog({ householdId, membership, onClose, onDone }: { householdId: number; membership: Membership; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [validTo, setValidTo] = useState(todayIso())
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={t('members.leaveTitle')}
      submitLabel={t('members.leave')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(requiredDate(validTo), after(validTo, membership.validFrom))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await leaveMember(householdId, membership.membershipId, validTo)
      }}
    >
      <p>
        <PersonName id={membership.personId} /> · {t('period.startedOn', { date: formatDate(membership.validFrom) })}
      </p>
      <DateField label={t('members.leaveDate')} value={validTo} onChange={setValidTo} error={error} hint={t('members.leaveDateHint')} />
    </FormDialog>
  )
}

/** Đổi chủ hộ sang một thành viên đang mở; chủ cũ ở lại với vai trò thành viên (BM-008c). */
function HeadTransferDialog({ household, members, onClose, onDone }: { household: Household; members: Membership[]; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [membershipId, setMembershipId] = useState('')
  const [transferDate, setTransferDate] = useState(todayIso())
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const names = useQuery(() => Promise.all(members.map((member) => personLookup.get(member.personId))), [members.map((member) => member.membershipId).join()])
  const selected = members.find((member) => String(member.membershipId) === membershipId)
  return (
    <FormDialog
      title={t('members.headTransferTitle', { code: household.householdCode })}
      submitLabel={t('members.headTransfer')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          member: selected ? null : t('validation.required'),
          transferDate: first(requiredDate(transferDate), after(transferDate, household.validFrom), selected ? after(transferDate, selected.validFrom) : null),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!selected) return
        await transferHead(household.householdId, { newHeadMembershipId: selected.membershipId, transferDate })
      }}
    >
      <SelectField
        label={t('members.newHead')}
        value={membershipId}
        onChange={setMembershipId}
        options={members.map((member, index) => ({
          value: String(member.membershipId),
          label: `${names.data?.[index]?.fullName ?? `#${member.personId}`} · ${t('period.startedOn', { date: formatDate(member.validFrom) })}`,
        }))}
        placeholder={t('form.choose')}
        error={errors.member}
      />
      <DateField label={t('members.transferDate')} value={transferDate} onChange={setTransferDate} error={errors.transferDate} hint={t('members.transferDateHint')} />
    </FormDialog>
  )
}

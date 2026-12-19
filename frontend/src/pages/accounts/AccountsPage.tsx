import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { AccountStatus, RoleCode } from '../../api/auth'
import { assignRole, disableAccount, enableAccount, removeRole, searchAccounts, type UserProfile } from '../../api/identity'
import { useAuth } from '../../auth/useAuth'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { businessDateOf } from '../../lib/dates'
import { formatDate } from '../../lib/format'
import {
  compareDate,
  compareRank,
  compareText,
  compareVietnameseName,
  matchesDateRange,
  matchesOptions,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { blankToNull, maxLength } from '../../lib/validation'

const ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const STATUSES: readonly AccountStatus[] = ['PENDING_VERIFICATION', 'ACTIVE', 'DISABLED']
type Action = 'assign' | 'remove' | 'disable' | 'enable'
type Filters = { username: string; status: AccountStatus | ''; role: RoleCode | '' }

const ACCOUNT_COMPARATORS = {
  username: (a: UserProfile, b: UserProfile) => compareText(a.username, b.username),
  person: (a: UserProfile, b: UserProfile) => compareVietnameseName(a.person?.fullName, b.person?.fullName),
  status: (a: UserProfile, b: UserProfile) => compareRank(STATUSES)(a.status, b.status),
  createdAt: (a: UserProfile, b: UserProfile) => compareDate(a.createdAt, b.createdAt),
}

/** Tìm tài khoản, gán/thu hồi vai trò, vô hiệu hóa hoặc kích hoạt lại (identity mục 5). Chỉ ADMIN. */
export function AccountsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.accounts')
  const { state } = useAuth()
  const myUsername = state.status === 'authenticated' ? state.user.username : null
  const [draft, setDraft] = useState<Filters>({ username: '', status: '', role: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<{ account: UserProfile; kind: Action } | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [personFilter, setPersonFilter] = useState('')
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [roleMulti, setRoleMulti] = useState<string[]>([])
  const [createdRange, setCreatedRange] = useState<DateRange>({ from: '', to: '' })

  const hasClientFilter = Boolean(personFilter.trim() || statusMulti.length > 1 || roleMulti.length > 1 || createdRange.from || createdRange.to)
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as AccountStatus) : statusMulti.length > 1 ? '' : filters.status
  const serverRole = roleMulti.length === 1 ? (roleMulti[0] as RoleCode) : roleMulti.length > 1 ? '' : filters.role

  const accounts = useHybridPagedTable<UserProfile>({
    fetchPage: (p, size) =>
      searchAccounts({ username: filters.username.trim(), status: serverStatus, role: serverRole, page: p, size }),
    deps: [filters.username, serverStatus, serverRole, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([personFilter, statusMulti, roleMulti, createdRange]),
    clientFilter: (account) =>
      matchesText(account.person?.fullName, personFilter) &&
      matchesOptions(account.status, statusMulti) &&
      matchesOptions(account.roles, roleMulti) &&
      matchesDateRange(businessDateOf(account.createdAt), createdRange),
    comparators: ACCOUNT_COMPARATORS,
  })

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setStatusMulti(draft.status ? [draft.status] : [])
    setRoleMulti(draft.role ? [draft.role] : [])
  }

  function updateUsername(username: string) {
    setPage(0)
    setDraft((d) => ({ ...d, username }))
    setFilters((f) => ({ ...f, username }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as AccountStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function updateRoleMulti(next: string[]) {
    setPage(0)
    setRoleMulti(next)
    const single = next.length === 1 ? (next[0] as RoleCode) : ''
    setDraft((d) => ({ ...d, role: single }))
    setFilters((f) => ({ ...f, role: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ username: '', status: '', role: '' })
    setFilters({ username: '', status: '', role: '' })
    setPersonFilter('')
    setStatusMulti([])
    setRoleMulti([])
    setCreatedRange({ from: '', to: '' })
  }

  const statusOptions = STATUSES.map((value) => ({ value, label: t(`enum.AccountStatus.${value}`) }))
  const roleOptions = ROLES.map((value) => ({ value, label: t(`enum.RoleCode.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.username.trim()) list.push({ id: 'username', label: `${t('auth.login.username')}: ${filters.username.trim()}`, onRemove: () => updateUsername('') })
    if (personFilter.trim()) list.push({ id: 'person', label: `${t('profile.person')}: ${personFilter.trim()}`, onRemove: () => { setPage(0); setPersonFilter('') } })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('profile.status')}: ${statusMulti.map((v) => t(`enum.AccountStatus.${v as AccountStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (roleMulti.length > 0) list.push({ id: 'role', label: `${t('profile.roles')}: ${roleMulti.map((v) => t(`enum.RoleCode.${v as RoleCode}`)).join(', ')}`, onRemove: () => updateRoleMulti([]) })
    if (createdRange.from || createdRange.to) list.push({ id: 'created', label: `${t('common.createdAt')}: ${createdRange.from || '…'} – ${createdRange.to || '…'}`, onRemove: () => { setPage(0); setCreatedRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        username: t('auth.login.username'),
        person: t('profile.person'),
        status: t('profile.status'),
        createdAt: t('common.createdAt'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, personFilter, statusMulti, roleMulti, createdRange, sort, t])

  return (
    <div>
      <PageHeader title={t('nav.accounts')} description={t('accounts.description')} />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={apply} role="search">
          <TextField label={t('auth.login.username')} value={draft.username} onChange={(username) => setDraft({ ...draft, username })} />
          <SelectField<AccountStatus>
            label={t('profile.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={statusOptions}
            placeholder={t('form.all')}
          />
          <SelectField<RoleCode>
            label={t('accounts.role')}
            value={draft.role}
            onChange={(role) => setDraft({ ...draft, role })}
            options={roleOptions}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={accounts} isEmpty={(data) => data.items.length === 0} empty={t('accounts.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 960 }}>
                  <caption>{t('accounts.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('auth.login.username')}
                        columnKey="username"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.username, onChange: updateUsername }}
                      />
                      <ColumnHeader
                        label={t('profile.person')}
                        columnKey="person"
                        sortMode="name"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: personFilter, onChange: (v) => { setPage(0); setPersonFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('profile.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                      <ColumnHeader
                        label={t('profile.roles')}
                        columnKey="roles"
                        filter={{ kind: 'options', options: roleOptions, selected: roleMulti, onChange: updateRoleMulti }}
                      />
                      <ColumnHeader
                        label={t('common.createdAt')}
                        columnKey="createdAt"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: createdRange.from, to: createdRange.to, onChange: (from, to) => { setPage(0); setCreatedRange({ from, to }) } }}
                      />
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((account) => {
                      const self = account.username === myUsername
                      return (
                        <tr key={account.accountId}>
                          <th scope="row">
                            {account.username} <span className="bm-muted bm-tabular">#{account.accountId}</span>
                          </th>
                          <td>{account.person?.fullName ?? '—'}</td>
                          <td>
                            <StatusBadge status={account.status} label={t(`enum.AccountStatus.${account.status}`)} />
                          </td>
                          <td>
                            <span className="bm-row">
                              {account.roles.length === 0
                                ? '—'
                                : account.roles.map((role) => (
                                    <span key={role} className="bm-chip">
                                      {t(`enum.RoleCode.${role}`)}
                                    </span>
                                  ))}
                            </span>
                          </td>
                          <td className="bm-tabular">{formatDate(businessDateOf(account.createdAt))}</td>
                          <td className="bm-actions">
                            {self ? (
                              <span className="bm-hint">{t('accounts.self')}</span>
                            ) : (
                              <span className="bm-row" style={{ justifyContent: 'flex-end', flexWrap: 'nowrap' }}>
                                {account.status === 'ACTIVE' && account.roles.length < ROLES.length && (
                                  <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ account, kind: 'assign' })}>
                                    {t('accounts.assignRole')}
                                  </button>
                                )}
                                {account.roles.length > 0 && (
                                  <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ account, kind: 'remove' })}>
                                    {t('accounts.removeRole')}
                                  </button>
                                )}
                                {account.status === 'DISABLED' ? (
                                  <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ account, kind: 'enable' })}>
                                    {t('accounts.enable')}
                                  </button>
                                ) : (
                                  <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ account, kind: 'disable' })}>
                                    {t('accounts.disable')}
                                  </button>
                                )}
                              </span>
                            )}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setPage} />
            </>
          )}
        </QueryContent>
        <div className="bm-card__body">
          <p className="bm-hint">{t('accounts.reloginNotice')}</p>
        </div>
      </section>
      {action && <AccountActionDialog account={action.account} action={action.kind} onClose={() => setAction(null)} onDone={accounts.reload} />}
    </div>
  )
}

function AccountActionDialog({ account, action, onClose, onDone }: { account: UserProfile; action: Action; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [role, setRole] = useState<RoleCode | ''>('')
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const titles = {
    assign: t('accounts.assignRole'),
    remove: t('accounts.removeRole'),
    enable: t('accounts.enable'),
    disable: t('accounts.disable'),
  } as const
  const roleOptions = (action === 'assign' ? ROLES.filter((value) => !account.roles.includes(value)) : account.roles).map((value) => ({
    value,
    label: t(`enum.RoleCode.${value}`),
  }))
  const id = account.accountId

  return (
    <FormDialog
      title={`${titles[action]} · ${account.username}`}
      submitLabel={titles[action]}
      tone={action === 'disable' || action === 'remove' ? 'danger' : 'primary'}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          role: (action === 'assign' || action === 'remove') && !role ? t('validation.required') : null,
          reason: maxLength(reason, 255),
        }
        setErrors(result)
        return !result.role && !result.reason
      }}
      onSubmit={async () => {
        if (action === 'assign' && role) await assignRole(id, role)
        if (action === 'remove' && role) await removeRole(id, role)
        if (action === 'enable') await enableAccount(id)
        if (action === 'disable') await disableAccount(id, blankToNull(reason))
      }}
    >
      {(action === 'assign' || action === 'remove') && (
        <SelectField<RoleCode> label={t('accounts.role')} value={role} onChange={setRole} options={roleOptions} placeholder={t('form.choose')} error={errors.role} />
      )}
      {action === 'disable' && (
        <>
          <Alert tone="warning">{t('accounts.disableWarning')}</Alert>
          <TextField label={t('accounts.reason')} value={reason} onChange={setReason} error={errors.reason} optional />
        </>
      )}
      {action === 'enable' && <p>{t('accounts.enableHint')}</p>}
      <p className="bm-hint">{t('accounts.reloginNotice')}</p>
    </FormDialog>
  )
}

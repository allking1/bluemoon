import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { AccountStatus, RoleCode } from '../../api/auth'
import { assignRole, disableAccount, enableAccount, removeRole, searchAccounts, type UserProfile } from '../../api/identity'
import { useAuth } from '../../auth/useAuth'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { businessDateOf } from '../../lib/dates'
import { formatDate } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { blankToNull, maxLength } from '../../lib/validation'

const ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const STATUSES: readonly AccountStatus[] = ['PENDING_VERIFICATION', 'ACTIVE', 'DISABLED']
type Action = 'assign' | 'remove' | 'disable' | 'enable'
type Filters = { username: string; status: AccountStatus | ''; role: RoleCode | '' }

/** Tìm tài khoản, gán/thu hồi vai trò, vô hiệu hóa hoặc kích hoạt lại (identity mục 5). Chỉ ADMIN. */
export function AccountsPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.accounts')
  const { state } = useAuth()
  const myUsername = state.status === 'authenticated' ? state.user.username : null
  const [draft, setDraft] = useState<Filters>({ username: '', status: '', role: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<{ account: UserProfile; kind: Action } | null>(null)
  const accounts = useQuery(() => searchAccounts({ username: filters.username.trim(), status: filters.status, role: filters.role, page, size: pageSize }), [filters, page, pageSize])

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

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
            options={STATUSES.map((value) => ({ value, label: t(`enum.AccountStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <SelectField<RoleCode>
            label={t('accounts.role')}
            value={draft.role}
            onChange={(role) => setDraft({ ...draft, role })}
            options={ROLES.map((value) => ({ value, label: t(`enum.RoleCode.${value}`) }))}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={accounts} isEmpty={(data) => data.items.length === 0} empty={t('accounts.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 960 }}>
                  <caption>{t('accounts.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('auth.login.username')}</th>
                      <th scope="col">{t('profile.person')}</th>
                      <th scope="col">{t('profile.status')}</th>
                      <th scope="col">{t('profile.roles')}</th>
                      <th scope="col">{t('common.createdAt')}</th>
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

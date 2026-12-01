import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { RoleCode } from '../../api/auth'
import { assignRole, disableAccount, enableAccount, removeRole, type UserProfile } from '../../api/identity'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { usePageTitle } from '../../lib/usePageTitle'
import { blankToNull, integerBetween, maxLength } from '../../lib/validation'

const ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
type Action = 'assign' | 'remove' | 'disable' | 'enable'

/**
 * Quản trị tài khoản theo mã tài khoản (identity mục 5).
 * Backend chưa có API liệt kê hay xem một tài khoản, nên chỉ thấy thông tin sau khi thao tác.
 * Mã tài khoản lấy ở màn Đơn xác minh.
 */
export function AccountsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.accounts')
  const [accountIdText, setAccountIdText] = useState('')
  const [accountId, setAccountId] = useState<number | null>(null)
  const [idError, setIdError] = useState<string | null>(null)
  const [action, setAction] = useState<Action | null>(null)
  const [result, setResult] = useState<UserProfile | null>(null)

  function selectAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const error = integerBetween(accountIdText, 1, Number.MAX_SAFE_INTEGER)
    setIdError(error)
    if (error) return
    setAccountId(Number(accountIdText.trim()))
    setResult(null)
  }

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <PageHeader title={t('nav.accounts')} description={t('accounts.description')} />
      <Alert tone="info">{t('accounts.noListApi')}</Alert>
      <section className="bm-card">
        <form className="bm-filters" onSubmit={selectAccount}>
          <TextField label={t('profile.accountId')} value={accountIdText} onChange={setAccountIdText} error={idError} inputMode="numeric" />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('accounts.select')}
          </button>
        </form>
        {accountId !== null && (
          <div className="bm-card__body bm-stack">
            <p>{t('accounts.selected', { id: accountId })}</p>
            <div className="bm-row">
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setAction('assign')}>
                {t('accounts.assignRole')}
              </button>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setAction('remove')}>
                {t('accounts.removeRole')}
              </button>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setAction('enable')}>
                {t('accounts.enable')}
              </button>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setAction('disable')}>
                {t('accounts.disable')}
              </button>
            </div>
            <p className="bm-hint">{t('accounts.reloginNotice')}</p>
          </div>
        )}
      </section>

      {result && (
        <section className="bm-card" aria-labelledby="account-result">
          <div className="bm-card__header">
            <h2 id="account-result" className="bm-card__title">
              {t('accounts.result')}
            </h2>
          </div>
          <dl className="bm-dl bm-card__body">
            <div>
              <dt>{t('auth.login.username')}</dt>
              <dd>
                {result.username} <span className="bm-muted bm-tabular">#{result.accountId}</span>
              </dd>
            </div>
            <div>
              <dt>{t('profile.status')}</dt>
              <dd>
                <StatusBadge status={result.status} label={t(`enum.AccountStatus.${result.status}`)} />
              </dd>
            </div>
            <div>
              <dt>{t('profile.roles')}</dt>
              <dd className="bm-row">
                {result.roles.length === 0
                  ? '—'
                  : result.roles.map((role) => (
                      <span key={role} className="bm-chip">
                        {t(`enum.RoleCode.${role}`)}
                      </span>
                    ))}
              </dd>
            </div>
            <div>
              <dt>{t('profile.person')}</dt>
              <dd>{result.person?.fullName ?? '—'}</dd>
            </div>
          </dl>
        </section>
      )}

      {accountId !== null && action !== null && (
        <AccountActionDialog accountId={accountId} action={action} onClose={() => setAction(null)} onResult={setResult} />
      )}
    </div>
  )
}

function AccountActionDialog({
  accountId,
  action,
  onClose,
  onResult,
}: {
  accountId: number
  action: Action
  onClose: () => void
  onResult: (profile: UserProfile) => void
}) {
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

  return (
    <FormDialog
      title={`${titles[action]} · #${accountId}`}
      submitLabel={titles[action]}
      tone={action === 'disable' || action === 'remove' ? 'danger' : 'primary'}
      onClose={onClose}
      validate={() => {
        const result = {
          role: (action === 'assign' || action === 'remove') && !role ? t('validation.required') : null,
          reason: maxLength(reason, 255),
        }
        setErrors(result)
        return !result.role && !result.reason
      }}
      onSubmit={async () => {
        if (action === 'assign' && role) onResult(await assignRole(accountId, role))
        if (action === 'remove' && role) onResult(await removeRole(accountId, role))
        if (action === 'enable') onResult(await enableAccount(accountId))
        if (action === 'disable') onResult(await disableAccount(accountId, blankToNull(reason)))
      }}
    >
      {(action === 'assign' || action === 'remove') && (
        <SelectField<RoleCode>
          label={t('accounts.role')}
          value={role}
          onChange={setRole}
          options={ROLES.map((value) => ({ value, label: t(`enum.RoleCode.${value}`) }))}
          placeholder={t('form.choose')}
          error={errors.role}
        />
      )}
      {action === 'disable' && (
        <>
          <Alert tone="warning">{t('accounts.disableWarning')}</Alert>
          <TextField label={t('accounts.reason')} value={reason} onChange={setReason} error={errors.reason} optional />
        </>
      )}
      {action === 'enable' && <p>{t('accounts.enableHint')}</p>}
    </FormDialog>
  )
}

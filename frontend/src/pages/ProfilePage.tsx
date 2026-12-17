import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { changePassword, getMe, logoutAll } from '../api/identity'
import { useAuth } from '../auth/useAuth'
import { Alert } from '../components/Alert'
import { StatusBadge } from '../components/Badge'
import { FormDialog } from '../components/Dialog'
import { TextField } from '../components/form'
import { PageHeader } from '../components/PageHeader'
import { QueryContent } from '../components/QueryStates'
import { formatDateTime } from '../lib/format'
import { usePageTitle } from '../lib/usePageTitle'
import { useQuery } from '../lib/useQuery'
import { first, hasErrors, lengthBetween, required } from '../lib/validation'

/** Hồ sơ của tài khoản đang đăng nhập. Backend chưa có API để người dùng tự sửa hồ sơ (chỉ MANAGER/ADMIN). */
export function ProfilePage() {
  const { t } = useTranslation()
  usePageTitle('nav.profile')
  const { endSession } = useAuth()
  const me = useQuery(() => getMe(), [])
  const [dialog, setDialog] = useState<'password' | 'logoutAll' | null>(null)

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <PageHeader title={t('nav.profile')} />
      <QueryContent query={me}>
        {(profile) => (
          <>
            <section className="bm-card" aria-labelledby="profile-account">
              <div className="bm-card__header">
                <h2 id="profile-account" className="bm-card__title">
                  {t('profile.account')}
                </h2>
              </div>
              <dl className="bm-dl bm-card__body">
                <div>
                  <dt>{t('auth.login.username')}</dt>
                  <dd>{profile.username}</dd>
                </div>
                <div>
                  <dt>{t('profile.status')}</dt>
                  <dd>
                    <StatusBadge status={profile.status} label={t(`enum.AccountStatus.${profile.status}`)} />
                  </dd>
                </div>
                <div>
                  <dt>{t('profile.roles')}</dt>
                  <dd className="bm-row">
                    {profile.roles.length === 0
                      ? '—'
                      : profile.roles.map((role) => (
                          <span key={role} className="bm-chip">
                            {t(`enum.RoleCode.${role}`)}
                          </span>
                        ))}
                  </dd>
                </div>
                <div>
                  <dt>{t('profile.accountId')}</dt>
                  <dd className="bm-tabular">#{profile.accountId}</dd>
                </div>
                <div>
                  <dt>{t('profile.createdAt')}</dt>
                  <dd>{formatDateTime(profile.createdAt)}</dd>
                </div>
              </dl>
            </section>

            <section className="bm-card" aria-labelledby="profile-person">
              <div className="bm-card__header">
                <h2 id="profile-person" className="bm-card__title">
                  {t('profile.person')}
                </h2>
              </div>
              <div className="bm-card__body bm-stack">
                {profile.person ? (
                  <dl className="bm-dl">
                    <div>
                      <dt>{t('person.fullName')}</dt>
                      <dd>{profile.person.fullName}</dd>
                    </div>
                    <div>
                      <dt>{t('person.identityNumber')}</dt>
                      <dd className="bm-tabular">{profile.person.identityNumber ?? '—'}</dd>
                    </div>
                    <div>
                      <dt>{t('person.phoneNumber')}</dt>
                      <dd className="bm-tabular">{profile.person.phoneNumber ?? '—'}</dd>
                    </div>
                    <div>
                      <dt>{t('person.email')}</dt>
                      <dd>{profile.person.email ?? '—'}</dd>
                    </div>
                  </dl>
                ) : (
                  <p className="bm-muted">{t('profile.noPerson')}</p>
                )}
                <p className="bm-hint">{t('profile.editByManager')}</p>
              </div>
            </section>
          </>
        )}
      </QueryContent>

      <section className="bm-card" aria-labelledby="profile-security">
        <div className="bm-card__header">
          <h2 id="profile-security" className="bm-card__title">
            {t('profile.security')}
          </h2>
        </div>
        <div className="bm-card__body bm-stack">
          <p className="bm-muted">{t('profile.securityHint')}</p>
          <div className="bm-row">
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('password')}>
              {t('profile.changePassword')}
            </button>
            <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('logoutAll')}>
              {t('profile.logoutAll')}
            </button>
          </div>
        </div>
      </section>

      {dialog === 'password' && (
        <ChangePasswordDialog onClose={() => setDialog(null)} onChanged={() => endSession('passwordChanged')} />
      )}
      {dialog === 'logoutAll' && (
        <FormDialog
          title={t('profile.logoutAll')}
          submitLabel={t('profile.logoutAllConfirm')}
          tone="danger"
          onClose={() => setDialog(null)}
          onSubmit={async () => {
            await logoutAll()
          }}
          onDone={() => endSession('loggedOutAll')}
        >
          <Alert tone="warning">{t('profile.logoutAllWarning')}</Alert>
        </FormDialog>
      )}
    </div>
  )
}

function ChangePasswordDialog({ onClose, onChanged }: { onClose: () => void; onChanged: () => void }) {
  const { t } = useTranslation()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={t('profile.changePassword')}
      submitLabel={t('profile.changePassword')}
      onClose={onClose}
      validate={() => {
        const result = {
          current: required(current),
          next: first(required(next), lengthBetween(next, 6, 20)),
          confirm: confirm !== next ? t('validation.passwordMismatch') : null,
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        await changePassword(current, next)
      }}
      onDone={onChanged}
    >
      <Alert tone="info">{t('profile.changePasswordNotice')}</Alert>
      <TextField
        label={t('profile.currentPassword')}
        type="password"
        value={current}
        onChange={setCurrent}
        error={errors.current}
        autoComplete="current-password"
      />
      <TextField
        label={t('profile.newPassword')}
        type="password"
        value={next}
        onChange={setNext}
        error={errors.next}
        hint={t('auth.register.passwordHint')}
        autoComplete="new-password"
      />
      <TextField
        label={t('auth.register.confirmPassword')}
        type="password"
        value={confirm}
        onChange={setConfirm}
        error={errors.confirm}
        autoComplete="new-password"
      />
    </FormDialog>
  )
}

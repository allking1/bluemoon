import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { myVerificationRequests, submitVerification } from '../api/identity'
import { useAuth } from '../auth/useAuth'
import { Alert } from '../components/Alert'
import { StatusBadge } from '../components/Badge'
import { TextField } from '../components/form'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { QueryContent } from '../components/QueryStates'
import { ThemeToggle } from '../components/ThemeToggle'
import { errorMessage } from '../lib/errors'
import { formatDateTime } from '../lib/format'
import { usePageTitle } from '../lib/usePageTitle'
import { useQuery } from '../lib/useQuery'
import { blankToNull, first, hasErrors, maxLength, required } from '../lib/validation'

/**
 * Tài khoản tự đăng ký còn PENDING_VERIFICATION chưa có vai trò nghiệp vụ (L-06).
 * Khi ADMIN duyệt, server thu hồi phiên cũ nên người dùng phải đăng nhập lại để nhận quyền cư dân.
 */
export function PendingVerificationPage() {
  const { t } = useTranslation()
  usePageTitle('auth.pending.title')
  const { state, logout } = useAuth()
  const username = state.status === 'authenticated' ? state.user.username : ''
  const requests = useQuery(() => myVerificationRequests(), [username])
  const hasPending = requests.data?.some((request) => request.status === 'PENDING') ?? false

  return (
    <div className="bm-standalone">
      <div className="bm-standalone__top">
        <ThemeToggle />
        <LanguageSwitcher />
      </div>
      <main className="bm-card bm-standalone__card" style={{ maxWidth: 560 }}>
        <h1 className="bm-page-title" style={{ fontSize: 26 }}>
          {t('auth.pending.title')}
        </h1>
        <Alert tone="info">{t('auth.pending.body')}</Alert>
        <p className="bm-muted">{t('auth.pending.signedInAs', { username })}</p>

        <section className="bm-stack" aria-labelledby="my-requests">
          <h2 id="my-requests" className="bm-card__title">
            {t('auth.pending.myRequests')}
          </h2>
          <QueryContent query={requests} isEmpty={(list) => list.length === 0} empty={t('auth.pending.noRequests')}>
            {(list) => (
              <ul className="bm-stack" style={{ listStyle: 'none', margin: 0, padding: 0 }}>
                {list.map((request) => (
                  <li key={request.requestId} className="bm-card" style={{ padding: 16, boxShadow: 'none' }}>
                    <div className="bm-stack" style={{ gap: 8 }}>
                      <div className="bm-row" style={{ justifyContent: 'space-between' }}>
                        <strong>{request.claimedFullName}</strong>
                        <StatusBadge status={request.status} label={t(`enum.VerificationStatus.${request.status}`)} />
                      </div>
                      <p className="bm-muted">
                        {t('auth.pending.submittedAt', { time: formatDateTime(request.submittedAt) })}
                        {request.claimedUnitCode && ` · ${t('verification.claimedUnitCode')}: ${request.claimedUnitCode}`}
                      </p>
                      {/* Bị từ chối là lúc cần báo cho chính cư dân, nên dùng thông báo lỗi kèm lý do (DESIGN.md mục 5). */}
                      {request.status === 'REJECTED' && (
                        <Alert tone="danger">
                          {t('auth.pending.rejectedReason', { reason: request.reviewReason ?? '—' })}
                        </Alert>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </QueryContent>
          <div>
            <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={requests.reload}>
              {t('auth.pending.checkAgain')}
            </button>
          </div>
        </section>

        {requests.data !== undefined && !hasPending && <SubmitVerificationForm onSubmitted={requests.reload} />}

        <button type="button" className="bm-btn bm-btn--link" onClick={() => void logout()}>
          {t('common.logout')}
        </button>
      </main>
    </div>
  )
}

function SubmitVerificationForm({ onSubmitted }: { onSubmitted: () => void }) {
  const { t } = useTranslation()
  const [fullName, setFullName] = useState('')
  const [unitCode, setUnitCode] = useState('')
  const [errors, setErrors] = useState<{ fullName?: string | null; unitCode?: string | null }>({})
  const [submitError, setSubmitError] = useState<unknown>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next = { fullName: first(required(fullName), maxLength(fullName, 200)), unitCode: maxLength(unitCode, 40) }
    setErrors(next)
    setSubmitError(null)
    if (hasErrors(next)) return
    setSubmitting(true)
    try {
      await submitVerification(fullName.trim(), blankToNull(unitCode))
      setFullName('')
      setUnitCode('')
      onSubmitted()
    } catch (error) {
      setSubmitError(error)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="bm-stack" aria-labelledby="new-request">
      <h2 id="new-request" className="bm-card__title">
        {t('auth.pending.newRequest')}
      </h2>
      {submitError !== null && <Alert tone="danger">{errorMessage(submitError)}</Alert>}
      <form className="bm-form" onSubmit={handleSubmit} noValidate>
        <TextField label={t('verification.claimedFullName')} value={fullName} onChange={setFullName} error={errors.fullName} />
        <TextField
          label={t('verification.claimedUnitCode')}
          value={unitCode}
          onChange={setUnitCode}
          error={errors.unitCode}
          optional
        />
        <div>
          <button type="submit" className="bm-btn bm-btn--primary" disabled={submitting}>
            {submitting ? t('common.saving') : t('auth.pending.submit')}
          </button>
        </div>
      </form>
    </section>
  )
}

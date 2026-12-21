import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, Navigate, useLocation } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { Alert } from '../components/Alert'
import type { PlainKey } from '../i18n/keys'
import { AlertIcon, MoonIcon, SantaHatIcon } from '../components/icons'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { ThemeToggle } from '../components/ThemeToggle'
import { loginErrorMessage } from '../lib/errors'
import { usePageTitle } from '../lib/usePageTitle'

type FieldErrors = { username?: PlainKey; password?: PlainKey }

export function LoginPage() {
  const { t } = useTranslation()
  usePageTitle('auth.login.title')
  const { state, login, canRestorePathAfterLogin } = useAuth()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  // Giữ lỗi gốc, dịch lúc render, để đổi ngôn ngữ thì thông báo cũng đổi theo.
  const [submitError, setSubmitError] = useState<unknown>(null)
  const [submitting, setSubmitting] = useState(false)

  const rawFrom = (location.state as { from?: unknown } | null)?.from
  const safeFrom =
    typeof rawFrom === 'string' && rawFrom.startsWith('/') && !rawFrom.startsWith('//') && rawFrom !== '/login'
      ? rawFrom
      : '/'
  const targetAfterLogin = canRestorePathAfterLogin ? safeFrom : '/'
  if (state.status === 'authenticated') return <Navigate to={targetAfterLogin} replace />
  const notice = state.status === 'anonymous' ? state.notice : undefined
  const noticeTone = notice === 'logoutFailed' || notice === 'accountSwitched' ? 'warning' : 'info'

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const errors: FieldErrors = {}
    if (!username.trim()) errors.username = 'auth.login.usernameRequired'
    if (!password) errors.password = 'auth.login.passwordRequired'
    setFieldErrors(errors)
    setSubmitError(null)
    if (errors.username || errors.password) return

    setSubmitting(true)
    try {
      await login(username.trim(), password)
    } catch (error) {
      setSubmitError(error)
      setPassword('')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="bm-standalone">
      <div className="bm-standalone__top">
        <ThemeToggle />
        <LanguageSwitcher />
      </div>
      <main className="bm-card bm-standalone__card">
        <div className="bm-row" style={{ gap: 12 }}>
          <span className="bm-brand__tile" style={{ color: 'var(--bm-surface)' }}>
            <MoonIcon />
            <SantaHatIcon className="bm-brand__hat" />
          </span>
          <span className="bm-brand__name">{t('common.appName')}</span>
        </div>
        <div className="bm-stack" style={{ gap: 6 }}>
          <h1 className="bm-page-title" style={{ fontSize: 28 }}>
            {t('auth.login.title')}
          </h1>
          <p className="bm-muted">{t('auth.login.subtitle')}</p>
        </div>

        {notice && !submitError && <Alert tone={noticeTone}>{t(`auth.login.${notice}`)}</Alert>}
        {submitError !== null && <Alert tone="danger">{loginErrorMessage(submitError)}</Alert>}

        <form className="bm-form" onSubmit={handleSubmit} noValidate>
          <div className="bm-field">
            <label className="bm-label" htmlFor="login-username">
              {t('auth.login.username')}
            </label>
            <input
              id="login-username"
              className="bm-input"
              name="username"
              autoComplete="username"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              aria-invalid={fieldErrors.username ? true : undefined}
              aria-describedby={fieldErrors.username ? 'login-username-error' : undefined}
            />
            {fieldErrors.username && (
              <p id="login-username-error" className="bm-field-error">
                <AlertIcon size={14} />
                {t(fieldErrors.username)}
              </p>
            )}
          </div>
          <div className="bm-field">
            <label className="bm-label" htmlFor="login-password">
              {t('auth.login.password')}
            </label>
            <input
              id="login-password"
              className="bm-input"
              type="password"
              name="password"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              aria-invalid={fieldErrors.password ? true : undefined}
              aria-describedby={fieldErrors.password ? 'login-password-error' : undefined}
            />
            {fieldErrors.password && (
              <p id="login-password-error" className="bm-field-error">
                <AlertIcon size={14} />
                {t(fieldErrors.password)}
              </p>
            )}
          </div>
          <button type="submit" className="bm-btn bm-btn--primary bm-btn--block" disabled={submitting}>
            {submitting ? t('auth.login.submitting') : t('auth.login.submit')}
          </button>
        </form>
        <p className="bm-muted">
          {t('auth.login.noAccount')} <Link to="/register">{t('auth.login.registerLink')}</Link>
        </p>
      </main>
    </div>
  )
}

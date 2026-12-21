import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { register } from '../api/identity'
import { Alert } from '../components/Alert'
import { TextField } from '../components/form'
import { MoonIcon, SantaHatIcon } from '../components/icons'
import { LanguageSwitcher } from '../components/LanguageSwitcher'
import { ThemeToggle } from '../components/ThemeToggle'
import { errorMessage } from '../lib/errors'
import { usePageTitle } from '../lib/usePageTitle'
import { blankToNull, first, hasErrors, lengthBetween, maxLength, required, type FieldErrors } from '../lib/validation'

type Field = 'username' | 'password' | 'confirmPassword' | 'claimedFullName' | 'claimedUnitCode'

/** Cư dân tự đăng ký: tài khoản ở trạng thái chờ xác minh, chưa có vai trò (BM-005, L-06). */
export function RegisterPage() {
  const { t } = useTranslation()
  usePageTitle('auth.register.title')
  const [values, setValues] = useState<Record<Field, string>>({
    username: '',
    password: '',
    confirmPassword: '',
    claimedFullName: '',
    claimedUnitCode: '',
  })
  const [errors, setErrors] = useState<FieldErrors<Field>>({})
  const [submitError, setSubmitError] = useState<unknown>(null)
  const [submitting, setSubmitting] = useState(false)
  const [done, setDone] = useState(false)

  const set = (field: Field) => (value: string) => setValues((current) => ({ ...current, [field]: value }))

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next: FieldErrors<Field> = {
      username: first(required(values.username), lengthBetween(values.username.trim(), 3, 64)) ?? undefined,
      password: first(required(values.password), lengthBetween(values.password, 6, 20)) ?? undefined,
      confirmPassword:
        values.confirmPassword !== values.password ? t('validation.passwordMismatch') : undefined,
      claimedFullName: first(required(values.claimedFullName), maxLength(values.claimedFullName, 200)) ?? undefined,
      claimedUnitCode: maxLength(values.claimedUnitCode, 40) ?? undefined,
    }
    setErrors(next)
    setSubmitError(null)
    if (hasErrors(next)) return
    setSubmitting(true)
    try {
      await register({
        username: values.username.trim(),
        password: values.password,
        claimedFullName: values.claimedFullName.trim(),
        claimedUnitCode: blankToNull(values.claimedUnitCode),
      })
      setDone(true)
    } catch (error) {
      setSubmitError(error)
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
        <h1 className="bm-page-title" style={{ fontSize: 28 }}>
          {t('auth.register.title')}
        </h1>
        {done ? (
          <>
            <Alert tone="info">{t('auth.register.success')}</Alert>
            <Link to="/login" className="bm-btn bm-btn--primary">
              {t('auth.register.goToLogin')}
            </Link>
          </>
        ) : (
          <>
            <p className="bm-muted">{t('auth.register.intro')}</p>
            {submitError !== null && <Alert tone="danger">{errorMessage(submitError)}</Alert>}
            <form className="bm-form" onSubmit={handleSubmit} noValidate>
              <TextField
                label={t('auth.login.username')}
                value={values.username}
                onChange={set('username')}
                error={errors.username}
                hint={t('auth.register.usernameHint')}
                autoComplete="username"
              />
              <TextField
                label={t('auth.login.password')}
                type="password"
                value={values.password}
                onChange={set('password')}
                error={errors.password}
                hint={t('auth.register.passwordHint')}
                autoComplete="new-password"
              />
              <TextField
                label={t('auth.register.confirmPassword')}
                type="password"
                value={values.confirmPassword}
                onChange={set('confirmPassword')}
                error={errors.confirmPassword}
                autoComplete="new-password"
              />
              <TextField
                label={t('verification.claimedFullName')}
                value={values.claimedFullName}
                onChange={set('claimedFullName')}
                error={errors.claimedFullName}
                autoComplete="name"
              />
              <TextField
                label={t('verification.claimedUnitCode')}
                value={values.claimedUnitCode}
                onChange={set('claimedUnitCode')}
                error={errors.claimedUnitCode}
                optional
              />
              <button type="submit" className="bm-btn bm-btn--primary bm-btn--block" disabled={submitting}>
                {submitting ? t('common.saving') : t('auth.register.submit')}
              </button>
            </form>
            <p className="bm-muted">
              {t('auth.register.haveAccount')} <Link to="/login">{t('auth.login.submit')}</Link>
            </p>
          </>
        )}
      </main>
    </div>
  )
}

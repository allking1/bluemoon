import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { errorMessage } from '../lib/errors'
import { Alert } from './Alert'

type DialogProps = { title: string; wide?: boolean; onClose: () => void; children: ReactNode }

/** Dùng <dialog> gốc: trình duyệt lo bẫy focus, phím Esc và nền mờ. Chỉ render khi đang mở. */
export function Dialog({ title, wide, onClose, children }: DialogProps) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  return (
    <dialog ref={ref} className={wide ? 'bm-dialog bm-dialog--wide' : 'bm-dialog'} aria-labelledby={titleId} onClose={onClose}>
      <div className="bm-dialog__header">
        <h2 id={titleId} className="bm-dialog__title">
          {title}
        </h2>
        <button type="button" className="bm-icon-btn" aria-label={t('common.close')} onClick={onClose}>
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      </div>
      {children}
    </dialog>
  )
}

type FormDialogProps = {
  title: string
  submitLabel: string
  tone?: 'primary' | 'danger'
  wide?: boolean
  onClose: () => void
  /** Trả false nếu dữ liệu chưa hợp lệ (lỗi đã đặt lên từng ô). */
  validate?: () => boolean
  onSubmit: () => Promise<void>
  /** Gọi sau khi gửi thành công, trước khi đóng (thường là tải lại dữ liệu). */
  onDone?: () => void
  children?: ReactNode
}

/** Hộp thoại có form: hiện lỗi API ở đầu form, khóa nút khi đang gửi, đóng khi thành công. */
export function FormDialog({ title, submitLabel, tone = 'primary', wide, onClose, validate, onSubmit, onDone, children }: FormDialogProps) {
  const { t } = useTranslation()
  const [error, setError] = useState<unknown>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (validate && !validate()) return
    setSubmitting(true)
    setError(null)
    try {
      await onSubmit()
      onDone?.()
      onClose()
    } catch (failure) {
      setError(failure)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Dialog title={title} wide={wide} onClose={onClose}>
      <form className="bm-dialog__body" onSubmit={handleSubmit} noValidate>
        {error !== null && <Alert tone="danger">{errorMessage(error)}</Alert>}
        {children}
        <div className="bm-dialog__actions">
          <button type="button" className="bm-btn bm-btn--secondary" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className={`bm-btn bm-btn--${tone}`} disabled={submitting}>
            {submitting ? t('common.saving') : submitLabel}
          </button>
        </div>
      </form>
    </Dialog>
  )
}

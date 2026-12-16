// Ô nhập có nhãn đặt trên, ghi chú, lỗi kèm icon (DESIGN.md 7.3). Trường tùy chọn ghi "(không bắt buộc)".
import { useId, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { AlertIcon } from './icons'

type ShellProps = {
  label: string
  error?: string | null
  hint?: ReactNode
  optional?: boolean
  children: (props: { id: string; describedBy: string | undefined; invalid: boolean }) => ReactNode
}

export function FieldShell({ label, error, hint, optional, children }: ShellProps) {
  const { t } = useTranslation()
  const id = useId()
  const hintId = hint ? `${id}-hint` : undefined
  const errorId = error ? `${id}-error` : undefined
  const describedBy = [hintId, errorId].filter(Boolean).join(' ') || undefined
  return (
    <div className="bm-field">
      <label className="bm-label" htmlFor={id}>
        {label}
        {optional && <span className="bm-label__optional"> ({t('form.optional')})</span>}
      </label>
      {hint && (
        <p id={hintId} className="bm-hint">
          {hint}
        </p>
      )}
      {children({ id, describedBy, invalid: Boolean(error) })}
      {error && (
        <p id={errorId} className="bm-field-error">
          <AlertIcon size={14} />
          {error}
        </p>
      )}
    </div>
  )
}

type CommonProps = {
  label: string
  value: string
  onChange: (value: string) => void
  error?: string | null
  hint?: ReactNode
  optional?: boolean
  disabled?: boolean
}

export function TextField({
  type = 'text',
  autoComplete,
  inputMode,
  maxLength,
  placeholder,
  ...props
}: CommonProps & {
  type?: 'text' | 'password' | 'email' | 'tel'
  autoComplete?: string
  inputMode?: 'text' | 'numeric' | 'decimal' | 'email' | 'tel'
  maxLength?: number
  placeholder?: string
}) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          className="bm-input"
          type={type}
          value={props.value}
          onChange={(event) => props.onChange(event.target.value)}
          disabled={props.disabled}
          autoComplete={autoComplete}
          inputMode={inputMode}
          maxLength={maxLength}
          placeholder={placeholder}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        />
      )}
    </FieldShell>
  )
}

export function DateField({ min, max, ...props }: CommonProps & { min?: string; max?: string }) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          className="bm-input"
          type="date"
          value={props.value}
          min={min}
          max={max}
          onChange={(event) => props.onChange(event.target.value)}
          disabled={props.disabled}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        />
      )}
    </FieldShell>
  )
}

export type Option<V extends string> = { value: V; label: string }

export function SelectField<V extends string>({
  options,
  placeholder,
  ...props
}: Omit<CommonProps, 'value' | 'onChange'> & {
  value: V | ''
  onChange: (value: V | '') => void
  options: readonly Option<V>[]
  placeholder?: string
}) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <select
          id={id}
          className="bm-select"
          value={props.value}
          onChange={(event) => props.onChange(event.target.value as V | '')}
          disabled={props.disabled}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        >
          {placeholder !== undefined && <option value="">{placeholder}</option>}
          {options.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      )}
    </FieldShell>
  )
}

/** Chọn tháng "YYYY-MM" (kỳ hóa đơn). */
export function MonthField(props: CommonProps) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          className="bm-input"
          type="month"
          value={props.value}
          onChange={(event) => props.onChange(event.target.value)}
          disabled={props.disabled}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        />
      )}
    </FieldShell>
  )
}

/** Ngày giờ theo giờ Việt Nam, giá trị "YYYY-MM-DDTHH:mm" (xem lib/dates businessDateTimeLocal). */
export function DateTimeField({ max, ...props }: CommonProps & { max?: string }) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          className="bm-input"
          type="datetime-local"
          value={props.value}
          max={max}
          onChange={(event) => props.onChange(event.target.value)}
          disabled={props.disabled}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        />
      )}
    </FieldShell>
  )
}

export function TextAreaField({ rows = 4, maxLength, ...props }: CommonProps & { rows?: number; maxLength?: number }) {
  return (
    <FieldShell label={props.label} error={props.error} hint={props.hint} optional={props.optional}>
      {({ id, describedBy, invalid }) => (
        <textarea
          id={id}
          className="bm-input bm-textarea"
          rows={rows}
          value={props.value}
          maxLength={maxLength}
          onChange={(event) => props.onChange(event.target.value)}
          disabled={props.disabled}
          aria-invalid={invalid || undefined}
          aria-describedby={describedBy}
        />
      )}
    </FieldShell>
  )
}

export function CheckboxField({
  label,
  checked,
  onChange,
  hint,
  disabled,
}: {
  label: string
  checked: boolean
  onChange: (checked: boolean) => void
  hint?: ReactNode
  disabled?: boolean
}) {
  const id = useId()
  return (
    <div className="bm-check">
      <input id={id} type="checkbox" checked={checked} disabled={disabled} onChange={(event) => onChange(event.target.checked)} />
      <div>
        <label htmlFor={id}>{label}</label>
        {hint && <p className="bm-hint">{hint}</p>}
      </div>
    </div>
  )
}

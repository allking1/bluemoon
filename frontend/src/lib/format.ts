// Định dạng hiển thị theo locale đang chọn; múi giờ và tiền tệ cố định (DESIGN.md mục 6, 12).
import i18n, { localeOf } from '../i18n'
import { BUSINESS_TIME_ZONE, lastEffectiveDay } from './dates'

const locale = () => localeOf(i18n.language)

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const [y, m, d] = iso.split('-').map(Number)
  return new Intl.DateTimeFormat(locale(), { timeZone: 'UTC', day: '2-digit', month: '2-digit', year: 'numeric' }).format(
    new Date(Date.UTC(y, m - 1, d)),
  )
}

/** "26/11/2026 19:47" theo giờ Asia/Ho_Chi_Minh. Ghép ngày trước giờ sau, vì vi-VN mặc định đặt giờ lên trước. */
export function formatDateTime(instant: string | null | undefined): string {
  if (!instant) return '—'
  const moment = new Date(instant)
  const date = new Intl.DateTimeFormat(locale(), {
    timeZone: BUSINESS_TIME_ZONE,
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  }).format(moment)
  const time = new Intl.DateTimeFormat(locale(), {
    timeZone: BUSINESS_TIME_ZONE,
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(moment)
  return `${date} ${time}`
}

/** "01/12/2026 – 31/12/2026" hoặc "01/12/2026 – nay" cho khoảng [validFrom, validTo). */
export function formatPeriod(validFrom: string, validTo: string | null): string {
  const end = validTo ? formatDate(lastEffectiveDay(validTo)) : i18n.t('period.present')
  return `${formatDate(validFrom)} – ${end}`
}

export function formatDecimal(value: number | string | null | undefined, fractionDigits = 2): string {
  if (value === null || value === undefined || value === '') return '—'
  return new Intl.NumberFormat(locale(), {
    minimumFractionDigits: fractionDigits,
    maximumFractionDigits: fractionDigits,
  }).format(Number(value))
}

export const formatArea = (value: number | string | null | undefined) =>
  value === null || value === undefined ? '—' : `${formatDecimal(value)} m²`

export const formatShare = (value: number | string | null | undefined) =>
  value === null || value === undefined ? i18n.t('ownership.shareUnknown') : `${formatDecimal(value)} %`

export const formatCount = (value: number) => new Intl.NumberFormat(locale()).format(value)

/** "2026-12" → "12/2026". */
export function formatMonth(month: string | null | undefined): string {
  if (!month) return '—'
  const [y, m] = month.split('-')
  return `${m}/${y}`
}

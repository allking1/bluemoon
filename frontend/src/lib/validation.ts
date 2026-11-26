// Kiểm tra định dạng phía client trước khi gửi, theo ràng buộc trong docs/api/*.md.
// Server vẫn là nơi kiểm tra cuối cùng; các hàm trả câu đã dịch hoặc null.
import i18n from '../i18n'
import { fractionDigits, integerDigits, normalizeDecimal } from './decimal'
import { todayIso } from './dates'
import { formatDate } from './format'

export type FieldErrors<K extends string> = Partial<Record<K, string>>

export const required = (value: string) => (value.trim() ? null : i18n.t('validation.required'))

export const maxLength = (value: string, max: number) =>
  value.trim().length <= max ? null : i18n.t('validation.maxLength', { max })

export const lengthBetween = (value: string, min: number, max: number) =>
  value.length >= min && value.length <= max ? null : i18n.t('validation.lengthBetween', { min, max })

export const integerBetween = (value: string, min: number, max: number) => {
  const text = value.trim()
  if (!/^-?\d+$/.test(text) || Number(text) < min || Number(text) > max) {
    return i18n.t('validation.integerBetween', { min, max })
  }
  return null
}

/** Số dương, tối đa `integer` chữ số phần nguyên và `fraction` chữ số thập phân (@Digits). */
export const positiveDecimal = (value: string, integer: number, fraction: number) => {
  const decimal = normalizeDecimal(value)
  if (decimal === null || Number(decimal) <= 0) return i18n.t('validation.positiveNumber')
  if (fractionDigits(decimal) > fraction || integerDigits(decimal) > integer) {
    return i18n.t('validation.decimalDigits', { integer, fraction })
  }
  return null
}

export const percentage = (value: string) => {
  const decimal = normalizeDecimal(value)
  if (decimal === null || Number(decimal) <= 0 || Number(decimal) > 100 || fractionDigits(decimal) > 2) {
    return i18n.t('validation.percentage')
  }
  return null
}

export const email = (value: string) =>
  !value.trim() || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim()) ? null : i18n.t('validation.email')

export const notFuture = (iso: string) =>
  iso && iso > todayIso() ? i18n.t('validation.notFuture', { today: formatDate(todayIso()) }) : null

export const after = (iso: string, reference: string | null) =>
  iso && reference && iso <= reference ? i18n.t('validation.after', { date: formatDate(reference) }) : null

export const requiredDate = (iso: string) => (iso ? null : i18n.t('validation.required'))

/** Gộp nhiều kiểm tra cho một ô: trả lỗi đầu tiên. */
export function first(...results: (string | null)[]): string | null {
  return results.find((result) => result !== null) ?? null
}

export function hasErrors(errors: Record<string, string | null | undefined>): boolean {
  return Object.values(errors).some(Boolean)
}

/** Chuỗi rỗng → null, để gửi các trường tùy chọn đúng như contract. */
export const blankToNull = (value: string) => (value.trim() ? value.trim() : null)

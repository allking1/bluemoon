// Ngày nghiệp vụ (DESIGN.md mục 6, L-14). Ngày hiệu lực là chuỗi YYYY-MM-DD, so sánh được như chuỗi.
export const BUSINESS_TIME_ZONE = 'Asia/Ho_Chi_Minh'

/** "Hôm nay" theo múi giờ nghiệp vụ, không theo giờ máy người dùng. */
export function todayIso(): string {
  // en-CA cho dạng YYYY-MM-DD
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: BUSINESS_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date())
}

export function addDaysIso(iso: string, days: number): string {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10)
}

export function firstDayOfMonthIso(iso: string, monthOffset = 0): string {
  const [y, m] = iso.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1 + monthOffset, 1)).toISOString().slice(0, 10)
}

export type PeriodState = 'scheduled' | 'current' | 'ended'

/** Trạng thái của khoảng nửa mở [validFrom, validTo) tại một ngày. */
export function periodState(validFrom: string, validTo: string | null, onDate: string = todayIso()): PeriodState {
  if (validFrom > onDate) return 'scheduled'
  if (validTo !== null && validTo <= onDate) return 'ended'
  return 'current'
}

/** Ngày cuối cùng còn hiệu lực = validTo − 1 ngày. Không bao giờ hiển thị validTo thô làm ngày kết thúc. */
export function lastEffectiveDay(validTo: string): string {
  return addDaysIso(validTo, -1)
}

export const isFuture = (iso: string) => iso > todayIso()

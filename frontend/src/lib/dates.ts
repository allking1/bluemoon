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

/** Tháng hiện tại "YYYY-MM" theo giờ Việt Nam. */
export const currentMonth = () => todayIso().slice(0, 7)

/** Cộng/trừ tháng cho "YYYY-MM". */
export function addMonths(month: string, offset: number): string {
  const [y, m] = month.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1 + offset, 1)).toISOString().slice(0, 7)
}

/** Thời điểm 00:00 giờ Việt Nam của một ngày, dạng ISO UTC (giờ Việt Nam không đổi theo mùa: +07:00). */
export const startOfBusinessDay = (iso: string) => new Date(`${iso}T00:00:00+07:00`).toISOString()

/** Giá trị cho <input type="datetime-local"> theo giờ Việt Nam: "YYYY-MM-DDTHH:mm". */
export function businessDateTimeLocal(instant: Date = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: BUSINESS_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(instant)
  const get = (type: string) => parts.find((part) => part.type === type)?.value ?? '00'
  return `${get('year')}-${get('month')}-${get('day')}T${get('hour')}:${get('minute')}`
}

/** Ngược lại với businessDateTimeLocal: "YYYY-MM-DDTHH:mm" giờ Việt Nam → ISO UTC. */
export const fromBusinessDateTimeLocal = (value: string) => new Date(`${value}:00+07:00`).toISOString()

/** Ngày YYYY-MM-DD theo giờ Việt Nam của một thời điểm ISO. */
export function businessDateOf(instant: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: BUSINESS_TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(instant))
}

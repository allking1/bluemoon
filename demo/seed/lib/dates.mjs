// Tính ngày nghiệp vụ tương đối theo múi giờ Asia/Ho_Chi_Minh (UTC+7).
// Đảm bảo các ngày quá khứ luôn <= hôm nay và thời điểm receivedAt luôn < hiện tại.

const VN_TZ = 'Asia/Ho_Chi_Minh'
const VN_OFFSET_MS = 7 * 60 * 60 * 1000

const pad2 = (n) => String(n).padStart(2, '0')

export function todayVn(now = new Date()) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: VN_TZ,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(now)
  const year = Number(parts.find((p) => p.type === 'year').value)
  const month = Number(parts.find((p) => p.type === 'month').value)
  const day = Number(parts.find((p) => p.type === 'day').value)
  return {
    year,
    month,
    day,
    ym: `${year}-${pad2(month)}`,
    iso: `${year}-${pad2(month)}-${pad2(day)}`,
  }
}

export function shiftMonth(ym, deltaMonths) {
  const [y, m] = ym.split('-').map(Number)
  const total = y * 12 + (m - 1) + deltaMonths
  const ny = Math.floor(total / 12)
  const nm = (total % 12) + 1
  return `${ny}-${pad2(nm)}`
}

export function daysInMonth(ym) {
  const [y, m] = ym.split('-').map(Number)
  return new Date(Date.UTC(y, m, 0)).getUTCDate()
}

export function monthDay(ym, day) {
  const clamped = Math.max(1, Math.min(day, daysInMonth(ym)))
  return `${ym}-${pad2(clamped)}`
}

export function addDays(isoDate, deltaDays) {
  const [y, m, d] = isoDate.split('-').map(Number)
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays))
  return `${dt.getUTCFullYear()}-${pad2(dt.getUTCMonth() + 1)}-${pad2(dt.getUTCDate())}`
}

/**
 * Chuyển ngày giờ VN (YYYY-MM-DD, giờ, phút) sang ISO UTC, đồng thời chặn không vượt quá (now - 2 phút)
 * để thỏa ràng buộc receivedAt <= hiện tại của backend collection.
 */
export function pastUtcIso(isoDate, hourVn = 9, minuteVn = 30) {
  const [y, m, d] = isoDate.split('-').map(Number)
  const utcMs = Date.UTC(y, m - 1, d, hourVn, minuteVn, 0) - VN_OFFSET_MS
  const safeMaxMs = Date.now() - 120_000
  return new Date(Math.min(utcMs, safeMaxMs)).toISOString()
}

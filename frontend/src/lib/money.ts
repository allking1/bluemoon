// Tiền VND: hiển thị không có phần thập phân (L-09 làm tròn về đồng); người dùng nhập được "1.500.000",
// "1,500,000" hoặc "1500000". Gửi lên dạng chuỗi số nguyên (DecimalString), không qua số thực.
import i18n, { localeOf } from '../i18n'

export function formatVnd(value: number | null | undefined): string {
  if (value === null || value === undefined) return '—'
  return new Intl.NumberFormat(localeOf(i18n.language), { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(value)
}

/** Đơn giá có thể lẻ tới 4 chữ số thập phân (vd 7.000,5 ₫/m²). */
export function formatUnitPrice(value: number): string {
  return new Intl.NumberFormat(localeOf(i18n.language), { style: 'currency', currency: 'VND', maximumFractionDigits: 4 }).format(value)
}

/** "1.500.000" → "1500000"; trả null nếu không phải số tiền nguyên dương. */
export function parseWholeVnd(input: string): string | null {
  const text = input.trim().replace(/[.,\s₫]/g, '')
  return /^\d+$/.test(text) && Number(text) > 0 ? text.replace(/^0+(?=\d)/, '') : null
}

/** Tổng các số tiền nguyên dạng chuỗi, cộng bằng BigInt để không mất chính xác. */
export function sumWholeVnd(values: readonly string[]): string {
  return values.reduce((total, value) => total + BigInt(value), 0n).toString()
}

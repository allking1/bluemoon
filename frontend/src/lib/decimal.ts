// Số thập phân người dùng nhập: chấp nhận dấu phẩy hoặc dấu chấm, giữ nguyên dạng chuỗi để gửi lên
// (xem DecimalString trong api/property.ts). Không chuyển qua số thực rồi mới gửi.

/** "75,5" → "75.5"; trả null nếu không phải số thập phân hợp lệ. */
export function normalizeDecimal(input: string): string | null {
  const text = input.trim().replace(',', '.')
  return /^\d+(\.\d+)?$/.test(text) ? text : null
}

export function fractionDigits(decimal: string): number {
  const dot = decimal.indexOf('.')
  return dot === -1 ? 0 : decimal.length - dot - 1
}

export function integerDigits(decimal: string): number {
  return decimal.split('.')[0].replace(/^0+(?=\d)/, '').length
}

/** Cộng các tỷ lệ phần trăm (tối đa 2 chữ số thập phân) bằng số nguyên phần trăm×100 để tránh sai số. */
export function sumPercentHundredths(values: (string | null)[]): number {
  return values.reduce((total, value) => {
    if (value === null) return total
    const [whole, frac = ''] = value.split('.')
    return total + Number(whole) * 100 + Number((frac + '00').slice(0, 2))
  }, 0)
}

/**
 * Số thập phân lấy từ API (JSON number, vd 0.1 cho 0.10) đổi lại thành chuỗi đúng 2 chữ số thập phân
 * như cột DECIMAL(…,2) trong DB, để gửi lại không bị coi là thay đổi giá trị.
 * Giá trị gốc có ≤ 2 chữ số thập phân nên toFixed(2) luôn ra đúng số đó.
 */
export function fromApiDecimal(value: number | null): string | null {
  return value === null ? null : value.toFixed(2)
}

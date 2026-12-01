import type vi from './locales/vi'

/** Mọi khóa lá của bản dịch có giá trị không chứa tham số {{…}}. */
type PlainLeaves<T, Prefix extends string = ''> = {
  [K in keyof T & string]: T[K] extends string
    ? T[K] extends `${string}{{${string}`
      ? never
      : `${Prefix}${K}`
    : PlainLeaves<T[K], `${Prefix}${K}.`>
}[keyof T & string]

/**
 * Khóa dịch không cần tham số. Dùng cho khóa truyền dưới dạng biến (nhãn menu, tiêu đề trang, lỗi ô nhập):
 * TypeScript vẫn kiểm tra khóa tồn tại, và chặn việc truyền nhầm khóa cần tham số.
 */
export type PlainKey = PlainLeaves<typeof vi>

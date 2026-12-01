import type vi from './vi'

// Cùng cấu trúc khóa với bản vi, nhưng giá trị là string bất kỳ (bản dịch).
type Widen<T> = { readonly [K in keyof T]: T[K] extends string ? string : Widen<T[K]> }

export type Translation = Widen<typeof vi>

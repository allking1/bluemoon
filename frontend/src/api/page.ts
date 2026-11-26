// Backend đang trả hai dạng phân trang:
// - identity (/persons, /verification-requests/pending): Page của Spring { content, number, ... }
// - property, residency: PageResponse dùng chung { items, page, ... } (docs/conventions.md mục 2)
// Frontend chuẩn hóa về một dạng để mọi màn hình dùng chung.
export type Paged<T> = {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

type SpringPage<T> = { content: T[]; number: number; size: number; totalElements: number; totalPages: number }

export function toPaged<T>(raw: Paged<T> | SpringPage<T>): Paged<T> {
  if ('items' in raw) return raw
  return { items: raw.content, page: raw.number, size: raw.size, totalElements: raw.totalElements, totalPages: raw.totalPages }
}

export const PAGE_SIZE = 20
/** Giới hạn trên của backend cho `size` (1..100). Dùng cho danh sách con thường ngắn như thành viên hộ. */
export const MAX_PAGE_SIZE = 100

export function queryString(params: Record<string, string | number | null | undefined>): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}

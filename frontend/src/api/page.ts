// Danh sách phân trang của mọi module dùng PageResponse chung (docs/conventions.md mục 2).
export type Paged<T> = {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export const PAGE_SIZE = 20
/** Giới hạn trên của backend cho `size` (1..100). Dùng cho danh sách con thường ngắn như thành viên hộ. */
export const MAX_PAGE_SIZE = 100

export function queryString(params: Record<string, string | number | boolean | null | undefined>): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}

/**
 * Đọc hết mọi trang của một danh sách (size 100) để tổng hợp phía client, vd báo cáo theo kỳ.
 * Dừng ở `maxPages` để một bộ lọc quá rộng không gửi hàng trăm request; `complete` cho biết đã đọc đủ chưa.
 */
export async function fetchAllPages<T>(
  load: (page: number, size: number) => Promise<Paged<T>>,
  maxPages = 30,
): Promise<{ items: T[]; totalElements: number; complete: boolean }> {
  const items: T[] = []
  for (let page = 0; page < maxPages; page += 1) {
    const result = await load(page, MAX_PAGE_SIZE)
    items.push(...result.items)
    if (page + 1 >= result.totalPages) return { items, totalElements: result.totalElements, complete: true }
  }
  return { items, totalElements: items.length, complete: false }
}

// Bộ hàm so sánh và lọc chuẩn hóa dùng chung cho mọi bảng dữ liệu BlueMoon.

export type SortDir = 'asc' | 'desc'
export type SortState = { key: string; dir: SortDir } | null
export type DateRange = { from: string; to: string }

const textCollator = new Intl.Collator('vi', { numeric: true, sensitivity: 'base' })
const nameCollator = new Intl.Collator('vi', { sensitivity: 'base' })

const PRIORITY_RANK: Record<string, number> = {
  NORMAL: 1,
  IMPORTANT: 2,
  URGENT: 3,
}

export function normalizeSearchText(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim()
}

function isEmpty(value: unknown): boolean {
  return value === null || value === undefined || value === ''
}

function splitVietnameseName(fullName: string): { given: string; full: string } {
  const full = fullName.trim().replace(/\s+/g, ' ')
  const parts = full.split(' ')
  return { given: parts[parts.length - 1] ?? full, full }
}

/**
 * So sánh theo giá trị có xử lý null/rỗng luôn nằm cuối, bất kể tăng hay giảm.
 */
function withEmptyLast<T>(a: T | null | undefined, b: T | null | undefined, cmp: (x: T, y: T) => number): number {
  const aEmpty = isEmpty(a)
  const bEmpty = isEmpty(b)
  if (aEmpty && bEmpty) return 0
  if (aEmpty) return 1
  if (bEmpty) return -1
  return cmp(a as T, b as T)
}

export function compareVietnameseName(a: string | null | undefined, b: string | null | undefined): number {
  return withEmptyLast(a, b, (x, y) => {
    const na = splitVietnameseName(x)
    const nb = splitVietnameseName(y)
    const byGiven = nameCollator.compare(na.given, nb.given)
    if (byGiven !== 0) return byGiven
    return nameCollator.compare(na.full, nb.full)
  })
}

export function compareText(a: string | null | undefined, b: string | null | undefined): number {
  return withEmptyLast(a, b, (x, y) => textCollator.compare(x, y))
}

export function compareNumber(a: number | string | null | undefined, b: number | string | null | undefined): number {
  const na = isEmpty(a) ? null : Number(a)
  const nb = isEmpty(b) ? null : Number(b)
  return withEmptyLast(
    na !== null && Number.isFinite(na) ? na : null,
    nb !== null && Number.isFinite(nb) ? nb : null,
    (x, y) => x - y,
  )
}

export function compareDate(a: string | null | undefined, b: string | null | undefined): number {
  return withEmptyLast(a, b, (x, y) => (x < y ? -1 : x > y ? 1 : 0))
}

export function comparePriority(a: string | null | undefined, b: string | null | undefined): number {
  return withEmptyLast(a, b, (x, y) => (PRIORITY_RANK[x] ?? 0) - (PRIORITY_RANK[y] ?? 0))
}

export function compareRank(order: readonly string[]): (a: string | null | undefined, b: string | null | undefined) => number {
  const rank = new Map<string, number>()
  order.forEach((value, idx) => rank.set(value, idx))
  return (a, b) => withEmptyLast(a, b, (x, y) => (rank.get(x) ?? order.length) - (rank.get(y) ?? order.length))
}

export function matchesText(value: string | null | undefined, query: string): boolean {
  const q = normalizeSearchText(query)
  if (!q) return true
  if (value === null || value === undefined) return false
  return normalizeSearchText(value).includes(q)
}

export function matchesOptions(value: string | readonly string[] | null | undefined, selected: readonly string[]): boolean {
  if (selected.length === 0) return true
  if (value === null || value === undefined) return false
  if (Array.isArray(value)) {
    return value.some((item) => selected.includes(item))
  }
  return selected.includes(value as string)
}

export function matchesNumber(value: number | string | null | undefined, query: string): boolean {
  const trimmed = query.trim()
  if (!trimmed) return true
  if (isEmpty(value)) return false
  const target = Number(trimmed)
  if (!Number.isFinite(target)) return true
  return Number(value) === target
}

export function matchesMonth(value: string | null | undefined, month: string): boolean {
  const m = month.trim()
  if (!m) return true
  if (!value) return false
  return value.slice(0, 7) === m
}

export function matchesDateRange(value: string | null | undefined, range: DateRange): boolean {
  const from = range.from.trim()
  const to = range.to.trim()
  if (!from && !to) return true
  if (!value) return false
  const day = value.slice(0, 10)
  if (from && day < from) return false
  if (to && day > to) return false
  return true
}

/** Sắp xếp giữ nguyên vị trí phần tử rỗng ở cuối mảng ngay cả khi đảo chiều desc. */
export function sortItems<T>(
  items: readonly T[],
  sort: SortState,
  comparators: Record<string, (a: T, b: T) => number>,
  getValue?: Record<string, (item: T) => unknown>,
): T[] {
  if (!sort) return items.slice()
  const cmp = comparators[sort.key]
  if (!cmp) return items.slice()
  const getter = getValue?.[sort.key]
  const factor = sort.dir === 'asc' ? 1 : -1
  return items.slice().sort((a, b) => {
    if (getter) {
      const aEmpty = isEmpty(getter(a))
      const bEmpty = isEmpty(getter(b))
      if (aEmpty && bEmpty) return 0
      if (aEmpty) return 1
      if (bEmpty) return -1
    }
    return cmp(a, b) * factor
  })
}

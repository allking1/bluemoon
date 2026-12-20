import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { MAX_PAGE_SIZE, type Paged } from '../api/page'
import { usePageSize } from './pageSize'
import { sortItems, type SortState } from './tableSort'
import { useRefreshOnFocus, type QueryState } from './useQuery'

const HYBRID_FETCH_SIZE = MAX_PAGE_SIZE
const HYBRID_MAX_RECORDS = 500

type HybridOptions<T> = {
  fetchPage: (page: number, size: number) => Promise<Paged<T>>
  /** Dependency array xác định khi nào cần gọi lại server (thường là server filters). */
  deps: readonly unknown[]
  page: number
  /** Nếu truyền sẽ ghi đè lựa chọn số dòng chung từ `usePageSize()`. */
  pageSize?: number
  /** Giới hạn số dòng tải để lọc/sắp xếp toàn bộ. Mặc định là 500. */
  maxClientRecords?: number
  sort: SortState
  clientFilter?: (item: T) => boolean
  hasClientFilter?: boolean
  /** Chữ ký thay đổi khi tiêu chí lọc phía client thay đổi để tính lại trang. */
  clientFilterKey?: string
  comparators: Record<string, (a: T, b: T) => number>
  getValue?: Record<string, (item: T) => unknown>
}

type FetchResult<T> = {
  key: string
  paged: Paged<T> | undefined
  allItems: T[] | null
  error: unknown
}

/**
 * Hook Hybrid cho bảng phân trang:
 * - Khi không có sort/filter phía client: gọi API bình thường theo `page` và `pageSize` (từ `usePageSize()`).
 * - Khi có sort hoặc filter phía client: nếu tổng bản ghi nằm trong giới hạn, tự tải hết bằng `size = 100`
 *   rồi lọc/sắp xếp chính xác trên toàn tập và vẫn phân trang theo `pageSize`.
 */
export function useHybridPagedTable<T>(options: HybridOptions<T>): QueryState<Paged<T>> {
  const globalPageSize = usePageSize()
  const {
    fetchPage,
    deps,
    page,
    pageSize = globalPageSize,
    maxClientRecords = HYBRID_MAX_RECORDS,
    sort,
    clientFilter,
    hasClientFilter = false,
    clientFilterKey = '',
    comparators,
    getValue,
  } = options

  const needAll = Boolean(sort) || hasClientFilter
  const [nonce, setNonce] = useState(0)
  const fetchKey = JSON.stringify([...deps, pageSize, needAll ? 'all' : page, maxClientRecords, nonce])
  const [result, setResult] = useState<FetchResult<T>>({ key: '', paged: undefined, allItems: null, error: null })

  const fetchRef = useRef(fetchPage)
  useEffect(() => {
    fetchRef.current = fetchPage
  })

  useEffect(() => {
    let active = true
    const run = async () => {
      if (!needAll) {
        const data = await fetchRef.current(page, pageSize)
        if (active) setResult({ key: fetchKey, paged: data, allItems: null, error: null })
        return
      }
      const first = await fetchRef.current(0, HYBRID_FETCH_SIZE)
      if (first.totalElements > maxClientRecords) {
        // Tập dữ liệu lớn: giữ tốc độ bằng cách chỉ lấy đúng trang hiện tại.
        const single = await fetchRef.current(page, pageSize)
        if (active) setResult({ key: fetchKey, paged: single, allItems: null, error: null })
        return
      }
      let items = first.items
      if (first.totalPages > 1) {
        const rest = await Promise.all(
          Array.from({ length: first.totalPages - 1 }, (_, i) => fetchRef.current(i + 1, HYBRID_FETCH_SIZE)),
        )
        items = items.concat(...rest.map((r) => r.items))
      }
      if (active) setResult({ key: fetchKey, paged: first, allItems: items, error: null })
    }

    run().catch((error: unknown) => {
      if (active) setResult((previous) => ({ ...previous, key: fetchKey, error }))
    })
    return () => {
      active = false
    }
  }, [fetchKey, needAll, page, pageSize, maxClientRecords])

  const reload = useCallback(() => setNonce((v) => v + 1), [])
  useRefreshOnFocus(reload)
  const settled = result.key === fetchKey

  const data = useMemo<Paged<T> | undefined>(() => {
    if (!result.paged) return undefined
    const source = result.allItems
    if (source !== null) {
      const filtered = hasClientFilter && clientFilter ? source.filter(clientFilter) : source
      const sorted = sort ? sortItems(filtered, sort, comparators, getValue) : filtered
      const totalElements = sorted.length
      const totalPages = Math.max(1, Math.ceil(totalElements / pageSize))
      const safePage = Math.min(page, totalPages - 1)
      const items = sorted.slice(safePage * pageSize, (safePage + 1) * pageSize)
      return { items, page: safePage, size: pageSize, totalElements, totalPages }
    }
    if (!needAll) return result.paged
    // Khi vượt giới hạn tải, lọc/sắp xếp trên trang hiện tại.
    const filtered = hasClientFilter && clientFilter ? result.paged.items.filter(clientFilter) : result.paged.items
    const sorted = sort ? sortItems(filtered, sort, comparators, getValue) : filtered
    return { ...result.paged, items: sorted }
    // clientFilterKey đảm bảo tính lại khi tiêu chí lọc phía client đổi mà không phụ thuộc tham chiếu hàm.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [result.paged, result.allItems, needAll, hasClientFilter, clientFilterKey, sort, page, pageSize])

  const hasMorePagesWhenEmpty = needAll && result.allItems === null && data !== undefined &&
    data.totalElements > 0 && data.totalPages > 1 && data.items.length === 0
  return { data, error: settled ? result.error : null, loading: !settled, reload, hasMorePagesWhenEmpty }
}

/**
 * Hook đồng bộ cho bảng dữ liệu nhỏ / không phân trang.
 */
export function useClientTable<T>(
  items: readonly T[],
  comparators: Record<string, (a: T, b: T) => number>,
  options?: {
    initialSort?: SortState
    filter?: (item: T) => boolean
    filterKey?: string
    getValue?: Record<string, (item: T) => unknown>
  },
) {
  const [sort, setSort] = useState<SortState>(options?.initialSort ?? null)
  const filterKey = options?.filterKey ?? ''
  const sortedItems = useMemo(() => {
    const filtered = options?.filter ? items.filter(options.filter) : items
    return sortItems(filtered, sort, comparators, options?.getValue)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [items, sort, filterKey])

  return { sort, setSort, items: sortedItems }
}

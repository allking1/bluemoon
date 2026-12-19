// Số dòng mỗi trang cho mọi danh sách: một lựa chọn chung, lưu trong trình duyệt.
import { useSyncExternalStore } from 'react'

export const PAGE_SIZE_OPTIONS: readonly number[] = [5, 10, 20, 50]
export const DEFAULT_PAGE_SIZE = 10
const STORAGE_KEY = 'bluemoon.pageSize'

function read(): number {
  try {
    const stored = Number(window.localStorage.getItem(STORAGE_KEY))
    return PAGE_SIZE_OPTIONS.includes(stored) ? stored : DEFAULT_PAGE_SIZE
  } catch {
    return DEFAULT_PAGE_SIZE
  }
}

let current = read()
const listeners = new Set<() => void>()

export function setPageSize(size: number) {
  if (!PAGE_SIZE_OPTIONS.includes(size) || size === current) return
  current = size
  try {
    window.localStorage.setItem(STORAGE_KEY, String(size))
  } catch {
    // Trình duyệt chặn lưu trữ: vẫn đổi trong phiên hiện tại.
  }
  listeners.forEach((listener) => listener())
}

/** Số dòng mỗi trang hiện tại; component tự vẽ lại khi người dùng đổi ở bất kỳ bảng nào. */
export function usePageSize(): number {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => current,
  )
}

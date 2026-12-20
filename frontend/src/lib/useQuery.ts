import { useCallback, useEffect, useState } from 'react'

export type QueryState<T> = {
  hasMorePagesWhenEmpty?: boolean
  data: T | undefined
  error: unknown
  loading: boolean
  reload: () => void
}

type Result<T> = { key: string; data: T | undefined; error: unknown }

/**
 * Tải dữ liệu khi `deps` đổi. Giữ dữ liệu cũ trong lúc tải lại để bảng không nhảy.
 * "Đang tải" được suy ra từ việc kết quả hiện có thuộc về khóa cũ, nên effect không cần setState đồng bộ.
 * Kết quả của lần tải cũ bị bỏ nếu deps đã đổi trước khi nó trả về.
 */
export function useQuery<T>(load: () => Promise<T>, deps: readonly unknown[]): QueryState<T> {
  const [nonce, setNonce] = useState(0)
  const key = JSON.stringify([...deps, nonce])
  const [result, setResult] = useState<Result<T>>({ key: '', data: undefined, error: null })

  useEffect(() => {
    let active = true
    load().then(
      (data) => {
        if (active) setResult({ key, data, error: null })
      },
      (error: unknown) => {
        if (active) setResult((previous) => ({ key, data: previous.data, error }))
      },
    )
    return () => {
      active = false
    }
    // `load` là closure mới mỗi lần render; khóa truy vấn do `deps` của nơi gọi quyết định.
  }, [key]) // eslint-disable-line react-hooks/exhaustive-deps

  const reload = useCallback(() => setNonce((value) => value + 1), [])
  const settled = result.key === key
  return { data: result.data, error: settled ? result.error : null, loading: !settled, reload }
}

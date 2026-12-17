import { useCallback, useState } from 'react'
import type { DownloadedFile } from '../api/client'
import { errorMessage } from './errors'

/** Chạy một lần tải file, lưu về máy bằng tên server gợi ý (hoặc tên dự phòng). */
export function useDownload() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const download = useCallback(async (load: () => Promise<DownloadedFile>, fallbackName: string) => {
    setBusy(true)
    setError(null)
    try {
      const { blob, filename } = await load()
      saveBlob(blob, filename ?? fallbackName)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }, [])

  return { download, busy, error }
}

function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.append(link)
  link.click()
  link.remove()
  // Trình duyệt cần URL còn sống tới khi bắt đầu tải.
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

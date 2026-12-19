import { useEffect, useState } from 'react'
import QRCode from 'qrcode'

export function QrCodeImage({ payload, alt, size = 220 }: { payload: string; alt: string; size?: number }) {
  const [dataUrl, setDataUrl] = useState<string | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let active = true
    QRCode.toDataURL(payload, {
      width: size,
      margin: 2,
      errorCorrectionLevel: 'M',
    })
      .then((url) => {
        if (active) {
          setDataUrl(url)
          setFailed(false)
        }
      })
      .catch(() => {
        if (active) setFailed(true)
      })
    return () => {
      active = false
    }
  }, [payload, size])

  if (failed) {
    return <p className="bm-hint">{alt}</p>
  }
  if (!dataUrl) {
    return <div className="bm-qr-placeholder" style={{ width: size, height: size }} aria-hidden="true" />
  }
  return <img src={dataUrl} alt={alt} width={size} height={size} className="bm-qr-img" />
}

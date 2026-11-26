import type { ReactNode } from 'react'
import { AlertIcon, InfoIcon } from './icons'

type Props = { tone: 'info' | 'warning' | 'danger'; children: ReactNode }

/** Thông báo luôn có icon và chữ; không dựa vào màu đơn thuần (DESIGN.md 3.2). */
export function Alert({ tone, children }: Props) {
  return (
    <div className={`bm-alert bm-alert--${tone}`} role={tone === 'info' ? 'status' : 'alert'}>
      {tone === 'info' ? <InfoIcon /> : <AlertIcon />}
      <div>{children}</div>
    </div>
  )
}

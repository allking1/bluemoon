// Icon cho từng mục menu, chọn theo đường dẫn. Nét mảnh, trang trí nên aria-hidden: chữ đi kèm mới là thông tin.
import type { ReactNode } from 'react'

const PATHS: Record<string, ReactNode> = {
  // Tổng quan
  '/': <path d="M3 10.5 12 3l9 7.5M5 9v11h5v-6h4v6h5V9" />,
  // Thông báo
  '/notifications': <path d="M6 9a6 6 0 1 1 12 0c0 6 2.5 7.5 2.5 7.5h-17S6 15 6 9zM10 20a2 2 0 0 0 4 0" />,
  // Hồ sơ của tôi
  '/profile': (
    <>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5" />
    </>
  ),
  // Căn hộ
  '/units': <path d="M4 21V5l8-3v19M12 7l8 3v11M8 8h.01M8 12h.01M8 16h.01M16 13h.01M16 17h.01M2 21h20" />,
  // Thẻ gửi xe
  '/parking-cards': (
    <>
      <path d="M5 17h14M3 17v-4l2.5-5.5A2 2 0 0 1 7.3 6h9.4a2 2 0 0 1 1.8 1.5L21 13v4M3 13h18" />
      <circle cx="7" cy="17" r="2" />
      <circle cx="17" cy="17" r="2" />
    </>
  ),
  // Hộ & cư trú
  '/households': (
    <>
      <circle cx="9" cy="8" r="3.2" />
      <path d="M3 20c0-3.3 2.7-5.5 6-5.5s6 2.2 6 5.5" />
      <circle cx="17" cy="9" r="2.5" />
      <path d="M16 14.6c2.9.2 5 2.2 5 5.4" />
    </>
  ),
  // Hóa đơn
  '/invoices': <path d="M7 3h7l5 5v13H7zM14 3v5h5M10 12h6M10 16h6" />,
  // Thu tiền
  '/payments': (
    <>
      <path d="M3 7.5A2.5 2.5 0 0 1 5.5 5H18v4M3 7.5V18a2 2 0 0 0 2 2h15v-4M3 7.5A2.5 2.5 0 0 0 5.5 10H21v6" />
      <circle cx="16.5" cy="13" r="1" />
    </>
  ),
  // Đợt đóng góp
  '/campaigns': <path d="M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.6 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z" />,
  // Loại phí & đơn giá
  '/fee-types': (
    <>
      <path d="M3 12V4h8l10 10-8 8z" />
      <circle cx="7.5" cy="8.5" r="1.3" />
    </>
  ),
  // Báo cáo
  '/reports': <path d="M4 20V4M4 20h16M8 16v-4M12 16V8M16 16v-6M20 16v-9" />,
  // Cư dân (hồ sơ người)
  '/persons': (
    <>
      <rect x="3" y="5" width="18" height="14" rx="2" />
      <circle cx="9" cy="11" r="2.2" />
      <path d="M5.8 16c.5-1.6 1.7-2.4 3.2-2.4s2.7.8 3.2 2.4M14.5 10h3.5M14.5 13.5h3.5" />
    </>
  ),
  // Gửi thông báo
  '/notifications/manage': <path d="M3 10v4a1 1 0 0 0 1 1h3l6 4V5L7 9H4a1 1 0 0 0-1 1zM17 8.5a5 5 0 0 1 0 7M19.5 6a8.5 8.5 0 0 1 0 12" />,
  // Đơn xác minh
  '/verifications': <path d="M12 3 4.5 6v5.5c0 4.5 3.2 8.2 7.5 9.5 4.3-1.3 7.5-5 7.5-9.5V6zM8.5 12l2.5 2.5 4.5-5" />,
  // Tài khoản & vai trò
  '/accounts': (
    <>
      <circle cx="8" cy="15" r="4" />
      <path d="M11 12l9-9M16 7l3 3M14 9l2 2" />
    </>
  ),
}
// Mục của cư dân dùng chung icon với mục tương ứng của nhân viên.
const ALIASES: Record<string, string> = {
  '/my-household': '/households',
  '/my-units': '/units',
  '/my-invoices': '/invoices',
  '/my-campaigns': '/campaigns',
  '/my-parking-cards': '/parking-cards',
}

export function NavIcon({ path, size = 18 }: { path: string; size?: number }) {
  const shape = PATHS[ALIASES[path] ?? path]
  if (!shape) return null
  return (
    <svg
      className="bm-nav-icon"
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {shape}
    </svg>
  )
}

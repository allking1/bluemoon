import { useTranslation } from 'react-i18next'
import { periodState } from '../lib/dates'

export type BadgeTone = 'success' | 'neutral' | 'info' | 'warning' | 'danger'

/** Badge trạng thái: chấm đặc = đang hiệu lực, chấm rỗng = nháp/đóng/lên lịch (DESIGN.md 7.6). */
export function Badge({ tone, label, hollow }: { tone: BadgeTone; label: string; hollow?: boolean }) {
  return (
    <span className={`bm-badge bm-badge--${tone}`}>
      <span className={`bm-badge__dot${hollow ? ' bm-badge__dot--hollow' : ''}`} aria-hidden="true" />
      {label}
    </span>
  )
}

/** Trạng thái của khoảng [validFrom, validTo) tại `onDate` (mặc định hôm nay) — khi xem theo ngày, tính theo ngày đang xem. */
export function PeriodBadge({ validFrom, validTo, onDate }: { validFrom: string; validTo: string | null; onDate?: string }) {
  const { t } = useTranslation()
  const state = periodState(validFrom, validTo, onDate)
  if (state === 'current') return <Badge tone="success" label={t('period.current')} />
  if (state === 'scheduled') return <Badge tone="info" label={t('period.scheduled')} hollow />
  return <Badge tone="neutral" label={t('period.ended')} hollow />
}

const STATUS_TONES: Record<string, { tone: BadgeTone; hollow: boolean }> = {
  ACTIVE: { tone: 'success', hollow: false },
  APPROVED: { tone: 'success', hollow: false },
  DRAFT: { tone: 'neutral', hollow: true },
  CLOSED: { tone: 'neutral', hollow: true },
  DISABLED: { tone: 'neutral', hollow: true },
  REJECTED: { tone: 'neutral', hollow: true },
  PENDING: { tone: 'info', hollow: true },
  SUBMITTED: { tone: 'info', hollow: false },
  EXPIRED: { tone: 'neutral', hollow: true },
  PENDING_VERIFICATION: { tone: 'info', hollow: true },
  // Hóa đơn, thu tiền, đợt đóng góp, thông báo. Còn nợ là việc cần làm, không phải lỗi: dùng màu chính.
  ISSUED: { tone: 'success', hollow: false },
  CANCELLED: { tone: 'neutral', hollow: true },
  UNPAID: { tone: 'info', hollow: true },
  PARTIALLY_PAID: { tone: 'info', hollow: false },
  PAID: { tone: 'success', hollow: false },
  POSTED: { tone: 'success', hollow: false },
  VOIDED: { tone: 'neutral', hollow: true },
  REVOKED: { tone: 'neutral', hollow: true },
  OPEN: { tone: 'success', hollow: false },
  PUBLISHED: { tone: 'success', hollow: false },
}

/** Badge cho giá trị enum trạng thái; nhãn lấy từ khóa enum.<Enum>.<VALUE>. */
export function StatusBadge({ status, label }: { status: string; label: string }) {
  const style = STATUS_TONES[status] ?? { tone: 'neutral', hollow: true }
  return <Badge tone={style.tone} label={label} hollow={style.hollow} />
}

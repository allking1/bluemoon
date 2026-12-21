import { useTranslation } from 'react-i18next'
import type { NotificationPriority } from '../../api/notification'
import { Badge, type BadgeTone } from '../../components/Badge'

/** Khẩn và Quan trọng là cảnh báo gửi tới người đọc nên dùng đỏ/vàng; Thường dùng màu trung tính. */
const TONES: Record<NotificationPriority, BadgeTone> = { URGENT: 'danger', IMPORTANT: 'warning', NORMAL: 'neutral' }

export function PriorityBadge({ priority, showNormal = false }: { priority: NotificationPriority; showNormal?: boolean }) {
  const { t } = useTranslation()
  if (priority === 'NORMAL' && !showNormal) return null
  return <Badge tone={TONES[priority]} hollow={priority === 'NORMAL'} label={t(`enum.NotificationPriority.${priority}`)} />
}

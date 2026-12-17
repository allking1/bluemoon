import { useTranslation } from 'react-i18next'
import type { NotificationPriority } from '../../api/notification'
import { Badge } from '../../components/Badge'

/** Mức ưu tiên dùng màu chính, không dùng vàng/đỏ: đây là nội dung thông báo, không phải lỗi của hệ thống. */
export function PriorityBadge({ priority }: { priority: NotificationPriority }) {
  const { t } = useTranslation()
  if (priority === 'NORMAL') return null
  return <Badge tone="info" hollow={priority === 'IMPORTANT'} label={t(`enum.NotificationPriority.${priority}`)} />
}

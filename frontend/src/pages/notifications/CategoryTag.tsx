import { useTranslation } from 'react-i18next'
import type { NotificationCategory } from '../../api/notification'

/** Tag loại thông báo, mỗi loại một màu để dễ phân biệt khi lướt danh sách. */
export function CategoryTag({ category }: { category: NotificationCategory }) {
  const { t } = useTranslation()
  return <span className={`bm-tag bm-tag--${category.toLowerCase()}`}>{t(`enum.NotificationCategory.${category}`)}</span>
}

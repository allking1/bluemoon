// Contract: docs/api/notification.md (BM-022a, BM-022b).
import { apiRequest } from './client'
import { queryString, type Paged } from './page'

export type NotificationCategory = 'GENERAL' | 'MAINTENANCE' | 'VERIFICATION' | 'BILLING' | 'PAYMENT' | 'CONTRIBUTION'
export const NOTIFICATION_CATEGORIES: readonly NotificationCategory[] = ['GENERAL', 'MAINTENANCE', 'VERIFICATION', 'BILLING', 'PAYMENT', 'CONTRIBUTION']
export type NotificationPriority = 'NORMAL' | 'IMPORTANT' | 'URGENT'
export const NOTIFICATION_PRIORITIES: readonly NotificationPriority[] = ['NORMAL', 'IMPORTANT', 'URGENT']
export type NotificationTargetType = 'ALL_ACTIVE_ACCOUNTS' | 'BY_ROLE' | 'BY_FLOOR' | 'BY_UNIT' | 'BY_HOUSEHOLD' | 'SPECIFIC_ACCOUNTS'
export const NOTIFICATION_TARGET_TYPES: readonly NotificationTargetType[] = [
  'ALL_ACTIVE_ACCOUNTS',
  'BY_ROLE',
  'BY_FLOOR',
  'BY_UNIT',
  'BY_HOUSEHOLD',
  'SPECIFIC_ACCOUNTS',
]
export type UnitAudience = 'RESIDENTS_ONLY' | 'OWNERS_AND_BILLING' | 'ALL_RELATED'
export const UNIT_AUDIENCES: readonly UnitAudience[] = ['ALL_RELATED', 'RESIDENTS_ONLY', 'OWNERS_AND_BILLING']
export type NotificationStatus = 'DRAFT' | 'PUBLISHED'
export type NotificationSource = 'MANUAL' | 'SYSTEM'

export type MyNotification = {
  recipientId: number
  messageId: number
  sourceType: NotificationSource
  category: NotificationCategory
  priority: NotificationPriority
  title: string
  content: string
  referenceType: string | null
  referenceId: number | null
  read: boolean
  readAt: string | null
  deliveredAt: string
}

export type ManagedNotification = {
  messageId: number
  sourceType: NotificationSource
  category: NotificationCategory
  priority: NotificationPriority
  title: string
  content: string
  targetType: NotificationTargetType
  unitAudience: UnitAudience | null
  targetValues: string[]
  referenceType: string | null
  referenceId: number | null
  status: NotificationStatus
  createdByAccountId: number | null
  publishedByAccountId: number | null
  publishedAt: string | null
  createdAt: string
  version: number
  recipientCount: number
  readCount: number
}

export type NotificationInput = {
  title: string
  content: string
  category: NotificationCategory
  priority: NotificationPriority
  targetType: NotificationTargetType
  unitAudience: UnitAudience | null
  targetValues: string[]
  referenceType: string | null
  referenceId: number | null
}

export function myNotifications(params: {
  unreadOnly?: boolean | null
  category?: NotificationCategory | ''
  page: number
  size: number
}): Promise<Paged<MyNotification>> {
  return apiRequest(`/notifications/my${queryString(params)}`)
}

export const unreadNotificationCount = () => apiRequest<{ unreadCount: number }>('/notifications/my/unread-count')

export const markNotificationRead = (recipientId: number) =>
  apiRequest<MyNotification>(`/notifications/my/${recipientId}/read`, { method: 'POST' })

export const markAllNotificationsRead = () => apiRequest<{ markedCount: number }>('/notifications/my/read-all', { method: 'POST' })

export function searchManagedNotifications(params: {
  status?: NotificationStatus | ''
  category?: NotificationCategory | ''
  sourceType?: NotificationSource | ''
  targetType?: NotificationTargetType | ''
  page: number
  size: number
}): Promise<Paged<ManagedNotification>> {
  return apiRequest(`/notifications${queryString(params)}`)
}

export const createNotification = (input: NotificationInput & { publishImmediately: boolean }) =>
  apiRequest<ManagedNotification>('/notifications', { method: 'POST', json: input })

export const updateNotification = (id: number, input: NotificationInput & { version: number }) =>
  apiRequest<ManagedNotification>(`/notifications/${id}`, { method: 'PUT', json: input })

export const publishNotification = (id: number) =>
  apiRequest<ManagedNotification>(`/notifications/${id}/publish`, { method: 'POST' })

export const deleteNotification = (id: number) => apiRequest<void>(`/notifications/${id}`, { method: 'DELETE' })

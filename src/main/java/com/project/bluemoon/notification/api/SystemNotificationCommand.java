package com.project.bluemoon.notification.api;

import java.util.Collection;

/**
 * Yêu cầu phát thông báo hệ thống từ các module khác thông qua {@link NotificationPublisher}.
 */
public record SystemNotificationCommand(
        NotificationApiCategory category,
        NotificationApiPriority priority,
        String title,
        String content,
        Collection<Long> recipientAccountIds,
        String referenceType,
        Long referenceId,
        String dedupKey
) {}

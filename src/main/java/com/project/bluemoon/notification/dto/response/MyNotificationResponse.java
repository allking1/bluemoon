package com.project.bluemoon.notification.dto.response;

import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationPriority;
import com.project.bluemoon.notification.entity.NotificationSourceType;

import java.time.Instant;

public record MyNotificationResponse(
        Long recipientId,
        Long messageId,
        NotificationSourceType sourceType,
        NotificationCategory category,
        NotificationPriority priority,
        String title,
        String content,
        String referenceType,
        Long referenceId,
        boolean read,
        Instant readAt,
        Instant deliveredAt
) {}

package com.project.bluemoon.notification.dto.response;

import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessageStatus;
import com.project.bluemoon.notification.entity.NotificationPriority;
import com.project.bluemoon.notification.entity.NotificationSourceType;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;

import java.time.Instant;
import java.util.List;

public record NotificationManageResponse(
        Long messageId,
        NotificationSourceType sourceType,
        NotificationCategory category,
        NotificationPriority priority,
        String title,
        String content,
        NotificationTargetType targetType,
        NotificationUnitAudience unitAudience,
        List<String> targetValues,
        String referenceType,
        Long referenceId,
        NotificationMessageStatus status,
        Long createdByAccountId,
        Long publishedByAccountId,
        Instant publishedAt,
        Instant createdAt,
        Long version,
        long recipientCount,
        long readCount
) {}

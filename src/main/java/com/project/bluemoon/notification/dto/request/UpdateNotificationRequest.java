package com.project.bluemoon.notification.dto.request;

import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationPriority;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateNotificationRequest(
        @NotNull @Min(0) Long version,
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 10000) String content,
        @NotNull NotificationCategory category,
        @NotNull NotificationPriority priority,
        @NotNull NotificationTargetType targetType,
        NotificationUnitAudience unitAudience,
        @Size(max = 500) List<@Size(max = 64) String> targetValues,
        @Size(max = 40) String referenceType,
        @Positive Long referenceId
) {}

package com.project.bluemoon.notification.service;

import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import com.project.bluemoon.shared.exception.BusinessException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Chuẩn hóa và kiểm tra tính hợp lệ của bộ lọc đối tượng gửi thông báo.
 */
final class NotificationTargetValidator {

    private static final int MIN_FLOOR = -5;
    private static final int MAX_FLOOR = 200;
    private static final Set<String> ALLOWED_ROLES = Set.of("ADMIN", "MANAGER", "ACCOUNTANT", "USER");

    private NotificationTargetValidator() {}

    record NormalizedTarget(
            NotificationUnitAudience unitAudience,
            List<String> targetValues,
            String referenceType
    ) {}

    static NormalizedTarget validateAndNormalize(
            NotificationTargetType targetType,
            NotificationUnitAudience unitAudience,
            List<String> rawTargetValues,
            String rawReferenceType,
            Long referenceId) {
        String referenceType = normalizeOptionalText(rawReferenceType);
        if (referenceId != null && referenceType == null) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "referenceType is required when referenceId is provided");
        }

        NotificationUnitAudience normalizedAudience = normalizeAudience(targetType, unitAudience);
        List<String> normalizedValues = normalizeTargetValues(targetType, rawTargetValues);
        return new NormalizedTarget(normalizedAudience, normalizedValues, referenceType);
    }

    private static NotificationUnitAudience normalizeAudience(
            NotificationTargetType targetType, NotificationUnitAudience unitAudience) {
        boolean supportsUnitAudience = targetType == NotificationTargetType.BY_FLOOR
                || targetType == NotificationTargetType.BY_UNIT;
        if (supportsUnitAudience) {
            return unitAudience != null ? unitAudience : NotificationUnitAudience.ALL_RELATED;
        }
        if (unitAudience != null) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "unitAudience is only allowed for BY_FLOOR or BY_UNIT");
        }
        return null;
    }

    private static List<String> normalizeTargetValues(
            NotificationTargetType targetType, List<String> rawTargetValues) {
        if (targetType == NotificationTargetType.ALL_ACTIVE_ACCOUNTS) {
            if (rawTargetValues != null && rawTargetValues.stream().anyMatch(v -> v != null && !v.isBlank())) {
                throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                        "targetValues must be empty for ALL_ACTIVE_ACCOUNTS");
            }
            return List.of();
        }

        if (rawTargetValues == null || rawTargetValues.isEmpty()) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "targetValues must not be empty for " + targetType);
        }

        Set<String> normalized = new LinkedHashSet<>();
        for (String raw : rawTargetValues) {
            if (raw == null || raw.isBlank()) {
                throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                        "targetValues must not contain blank elements");
            }
            normalized.add(normalizeSingleValue(targetType, raw.trim()));
        }

        if (normalized.isEmpty()) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "targetValues must not be empty for " + targetType);
        }
        return List.copyOf(normalized);
    }

    private static String normalizeSingleValue(NotificationTargetType targetType, String trimmed) {
        return switch (targetType) {
            case BY_ROLE -> {
                String code = trimmed.toUpperCase(Locale.ROOT);
                if (code.startsWith("ROLE_")) {
                    code = code.substring("ROLE_".length());
                }
                if (!ALLOWED_ROLES.contains(code)) {
                    throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                            "Unsupported role target: " + trimmed);
                }
                yield code;
            }
            case BY_FLOOR -> {
                int floor = parseInteger(trimmed);
                if (floor < MIN_FLOOR || floor > MAX_FLOOR) {
                    throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                            "Floor number must be between " + MIN_FLOOR + " and " + MAX_FLOOR);
                }
                yield Integer.toString(floor);
            }
            case BY_UNIT, BY_HOUSEHOLD, SPECIFIC_ACCOUNTS -> {
                long id = parsePositiveLong(trimmed);
                yield Long.toString(id);
            }
            case ALL_ACTIVE_ACCOUNTS -> throw new IllegalStateException("Unexpected targetType");
        };
    }

    private static int parseInteger(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "Invalid integer target value: " + value);
        }
    }

    private static long parsePositiveLong(String value) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed <= 0) {
                throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                        "Target ID must be positive: " + value);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BusinessException(NotificationErrors.INVALID_TARGET_SPEC,
                    "Invalid numeric ID target value: " + value);
        }
    }

    private static String normalizeOptionalText(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}

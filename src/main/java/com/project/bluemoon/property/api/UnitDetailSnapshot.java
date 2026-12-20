package com.project.bluemoon.property.api;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Snapshot chi tiết căn hộ dùng qua ranh giới {@code property.api} (ví dụ cho {@code residency} hiển thị `/units/my`).
 */
public record UnitDetailSnapshot(
        Long id,
        String unitCode,
        Short floorNumber,
        UnitType unitType,
        BigDecimal billableAreaM2,
        UnitStatus status,
        Instant activatedAt
) {}

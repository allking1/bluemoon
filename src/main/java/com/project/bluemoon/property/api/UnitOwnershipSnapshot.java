package com.project.bluemoon.property.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Snapshot quan hệ sở hữu hiệu lực của căn hộ dùng qua ranh giới {@code property.api}.
 */
public record UnitOwnershipSnapshot(
        Long unitId,
        Long ownerPersonId,
        BigDecimal sharePercentage,
        LocalDate validFrom,
        LocalDate validTo
) {}

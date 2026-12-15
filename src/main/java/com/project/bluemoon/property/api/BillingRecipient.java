package com.project.bluemoon.property.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Snapshot người chịu phí và thông số căn tại mốc ngày 01 của kỳ tháng cho module billing (L-04).
 */
public record BillingRecipient(
        Long unitId,
        String unitCode,
        UnitType unitType,
        BigDecimal billableAreaM2,
        Long responsibilityId,
        Long responsiblePersonId,
        ResponsibilityType responsibilityType,
        Long ownershipId,
        LocalDate validFrom,
        LocalDate validTo
) {}
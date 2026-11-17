package com.project.bluemoon.property.api;

import java.math.BigDecimal;

public record UnitSummary(
        Long id,
        String unitCode,
        UnitType unitType,
        BigDecimal billableAreaM2,
        UnitStatus status
) {}

package com.project.bluemoon.property.dto.response;

import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import java.math.BigDecimal;

public record UnitSummaryResponse(
        Long id,
        String unitCode,
        UnitType unitType,
        BigDecimal billableAreaM2,
        UnitStatus status) {
}

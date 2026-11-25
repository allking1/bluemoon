package com.project.bluemoon.property.dto.response;

import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import java.math.BigDecimal;
import java.time.Instant;

public record UnitResponse(
    Long id,
    String unitCode,
    Short floorNumber,
    UnitType unitType,
    BigDecimal billableAreaM2,
    UnitStatus status,
    Instant activatedAt,
    Instant createdAt,
    Long version
) { }
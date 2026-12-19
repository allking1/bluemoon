package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.property.api.UnitType;
import java.time.LocalDate;

public record MyHouseholdOccupancyResponse(
        Long occupancyId,
        Long unitId,
        String unitCode,
        UnitType unitType,
        LocalDate validFrom,
        LocalDate validTo) {
}

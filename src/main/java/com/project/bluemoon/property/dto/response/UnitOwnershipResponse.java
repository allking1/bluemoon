package com.project.bluemoon.property.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record UnitOwnershipResponse(
        Long id,
        Long unitId,
        Long ownerPersonId,
        BigDecimal sharePercentage,
        LocalDate validFrom,
        LocalDate validTo,
        Instant recordedAt,
        Long closedByAccountId,
        Instant closedAt
) {}

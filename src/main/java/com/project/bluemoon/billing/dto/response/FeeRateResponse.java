package com.project.bluemoon.billing.dto.response;

import com.project.bluemoon.property.api.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record FeeRateResponse(
        Long id,
        Long feeTypeId,
        UnitType unitType,
        BigDecimal unitPrice,
        LocalDate validFrom,
        LocalDate validTo,
        Instant recordedAt,
        Long closedByAccountId,
        Instant closedAt
) {}
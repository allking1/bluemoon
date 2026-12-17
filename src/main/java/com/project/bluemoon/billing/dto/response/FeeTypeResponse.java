package com.project.bluemoon.billing.dto.response;

import com.project.bluemoon.billing.entity.CalculationMethod;
import java.time.Instant;

public record FeeTypeResponse(
        Long id,
        String feeCode,
        String feeName,
        CalculationMethod calculationMethod,
        String unitOfMeasure,
        boolean mandatory,
        boolean active,
        Instant createdAt,
        Long version
) {}
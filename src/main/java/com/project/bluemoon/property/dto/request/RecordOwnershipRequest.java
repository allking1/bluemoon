package com.project.bluemoon.property.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RecordOwnershipRequest(
        @NotNull Long ownerPersonId,
        @DecimalMin(value = "0.0", inclusive = false)
        @DecimalMax(value = "100.0", inclusive = true)
        @Digits(integer = 3, fraction = 2)
        BigDecimal sharePercentage,
        @NotNull LocalDate validFrom,
        LocalDate validTo
) {}

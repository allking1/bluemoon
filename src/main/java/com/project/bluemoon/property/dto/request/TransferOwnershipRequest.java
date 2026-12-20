package com.project.bluemoon.property.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TransferOwnershipRequest(
        @NotNull LocalDate transferDate,
        @NotEmpty @Size(max = 50) List<@Valid NewOwnerShare> newOwners,
        Long billingResponsiblePersonId,
        @Size(max = 255) String billingEvidenceRef
) {
    public record NewOwnerShare(
            @NotNull Long ownerPersonId,
            @DecimalMin(value = "0.0", inclusive = false)
            @DecimalMax(value = "100.0", inclusive = true)
            @Digits(integer = 3, fraction = 2)
            BigDecimal sharePercentage
    ) {}
}
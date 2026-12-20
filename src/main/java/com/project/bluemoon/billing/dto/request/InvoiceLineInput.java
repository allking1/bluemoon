package com.project.bluemoon.billing.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record InvoiceLineInput(
        @NotNull(message = "feeTypeId is required")
        Long feeTypeId,

        @DecimalMin(value = "0.0001", message = "quantity must be strictly positive")
        @Digits(integer = 10, fraction = 4, message = "quantity has invalid precision")
        BigDecimal quantity,

        @DecimalMin(value = "1", message = "externalAmount must be positive")
        @Digits(integer = 14, fraction = 0, message = "externalAmount must be whole VND and fit unit_price precision")
        BigDecimal externalAmount,

        @Size(max = 255, message = "description must be at most 255 characters")
        String description
) {}
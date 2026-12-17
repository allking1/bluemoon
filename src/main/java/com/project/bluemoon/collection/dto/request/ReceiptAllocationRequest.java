package com.project.bluemoon.collection.dto.request;

import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record ReceiptAllocationRequest(
        @NotNull(message = "purposeType is required")
        ReceiptPurposeType purposeType,

        Long invoiceLineId,

        Long campaignId,

        Long householdId,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "1", message = "amount must be positive")
        @Digits(integer = 18, fraction = 0, message = "amount must be whole VND")
        BigDecimal amount
) {}
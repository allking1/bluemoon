package com.project.bluemoon.collection.dto.request;

import com.project.bluemoon.collection.entity.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record RecordPaymentRequest(
        Long payerPersonId,

        @Size(max = 200, message = "payerName must be at most 200 characters")
        String payerName,

        @NotNull(message = "totalAmount is required")
        @DecimalMin(value = "1", message = "totalAmount must be positive")
        @Digits(integer = 18, fraction = 0, message = "totalAmount must be whole VND")
        BigDecimal totalAmount,

        @NotNull(message = "paymentMethod is required")
        PaymentMethod paymentMethod,

        @Size(max = 100, message = "bankReference must be at most 100 characters")
        String bankReference,

        Instant receivedAt,

        @NotEmpty(message = "receipts must not be empty")
        @Valid
        List<ReceiptAllocationRequest> receipts
) {}
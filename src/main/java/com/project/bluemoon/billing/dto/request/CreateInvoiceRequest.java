package com.project.bluemoon.billing.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public record CreateInvoiceRequest(
        @NotNull(message = "unitId is required")
        @Positive(message = "unitId must be positive")
        Long unitId,

        @NotNull(message = "billingMonth is required")
        YearMonth billingMonth,

        @NotNull(message = "dueDate is required")
        LocalDate dueDate,

        @NotEmpty(message = "lines must not be empty")
        @Valid
        List<InvoiceLineInput> lines
) {}
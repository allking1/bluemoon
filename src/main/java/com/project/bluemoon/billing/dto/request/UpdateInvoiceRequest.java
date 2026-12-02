package com.project.bluemoon.billing.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

public record UpdateInvoiceRequest(
        @NotNull(message = "dueDate is required")
        LocalDate dueDate,

        @NotEmpty(message = "lines must not be empty")
        @Valid
        List<InvoiceLineInput> lines,

        @NotNull(message = "version is required")
        @Min(value = 0, message = "version must be >= 0")
        Long version
) {}
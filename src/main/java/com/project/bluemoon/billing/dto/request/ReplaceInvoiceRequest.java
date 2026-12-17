package com.project.bluemoon.billing.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record ReplaceInvoiceRequest(
        @Size(max = 255, message = "cancellationReason must be at most 255 characters")
        String cancellationReason,

        @NotNull(message = "dueDate is required")
        LocalDate dueDate,

        @NotEmpty(message = "lines must not be empty")
        @Valid
        List<InvoiceLineInput> lines,

        boolean issueImmediately
) {}
package com.project.bluemoon.billing.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.YearMonth;

public record GenerateMonthlyInvoicesRequest(
        @NotNull(message = "billingMonth is required")
        YearMonth billingMonth,

        @NotNull(message = "dueDate is required")
        LocalDate dueDate,

        boolean issueImmediately
) {}
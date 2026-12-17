package com.project.bluemoon.billing.dto.response;

import java.time.YearMonth;
import java.util.List;

public record MonthlyInvoiceGenerationResponse(
        YearMonth billingMonth,
        int totalActiveUnits,
        int createdCount,
        int skippedCount,
        List<InvoiceSummaryResponse> createdInvoices,
        List<SkippedUnitGeneration> skippedUnits
) {}

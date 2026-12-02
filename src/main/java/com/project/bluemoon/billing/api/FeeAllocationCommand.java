package com.project.bluemoon.billing.api;

import java.math.BigDecimal;

/**
 * Yêu cầu phân bổ (hoặc hoàn đảo khi VOID) một số tiền nguyên đồng VND vào dòng hóa đơn.
 */
public record FeeAllocationCommand(
        long invoiceLineId,
        BigDecimal amount
) {}
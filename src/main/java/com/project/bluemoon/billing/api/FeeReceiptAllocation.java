package com.project.bluemoon.billing.api;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Kết quả phân bổ sau khi đã khóa dòng hóa đơn và cập nhật {@code paid_amount} thành công.
 */
public record FeeReceiptAllocation(
        long invoiceId,
        String invoiceNumber,
        long invoiceLineId,
        long billedPersonId,
        long unitId,
        String unitCodeSnapshot,
        YearMonth billingMonth,
        String descriptionSnapshot,
        BigDecimal allocatedAmount,
        BigDecimal remainingAfterAllocation
) {}
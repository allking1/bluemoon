package com.project.bluemoon.billing.dto.response;

import com.project.bluemoon.billing.entity.InvoicePaymentStatus;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.property.api.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

public record InvoiceSummaryResponse(
        Long id,
        String invoiceNumber,
        Long unitId,
        YearMonth billingMonth,
        int revisionNumber,
        Long billedPersonId,
        String billedPersonNameSnapshot,
        String unitCodeSnapshot,
        UnitType unitTypeSnapshot,
        LocalDate dueDate,
        InvoiceStatus status,
        InvoicePaymentStatus paymentStatus,
        BigDecimal totalAmount,
        BigDecimal totalPaidAmount,
        BigDecimal remainingAmount,
        Instant issuedAt,
        Long version
) {}
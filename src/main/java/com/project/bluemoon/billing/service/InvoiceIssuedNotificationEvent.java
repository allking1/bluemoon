package com.project.bluemoon.billing.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

record InvoiceIssuedNotificationEvent(
        long invoiceId,
        String invoiceNumber,
        String unitCode,
        YearMonth billingMonth,
        LocalDate dueDate,
        long billedPersonId,
        BigDecimal totalAmount
) {}

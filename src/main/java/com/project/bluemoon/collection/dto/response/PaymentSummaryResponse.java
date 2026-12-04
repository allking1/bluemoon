package com.project.bluemoon.collection.dto.response;

import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentSummaryResponse(
        Long id,
        String paymentNumber,
        Long payerPersonId,
        String payerNameSnapshot,
        BigDecimal totalAmount,
        PaymentMethod paymentMethod,
        String bankReference,
        Instant receivedAt,
        PaymentStatus status,
        int receiptCount,
        Long version
) {}
package com.project.bluemoon.collection.dto.response;

import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentResponse(
        Long id,
        String paymentNumber,
        Long payerPersonId,
        String payerNameSnapshot,
        BigDecimal totalAmount,
        PaymentMethod paymentMethod,
        String bankReference,
        Instant receivedAt,
        Long recordedByAccountId,
        Instant recordedAt,
        PaymentStatus status,
        String idempotencyKey,
        Long voidedByAccountId,
        Instant voidedAt,
        String voidReason,
        Long version,
        List<ReceiptResponse> receipts
) {}
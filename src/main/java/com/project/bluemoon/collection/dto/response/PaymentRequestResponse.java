package com.project.bluemoon.collection.dto.response;

import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import com.project.bluemoon.collection.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentRequestResponse(
        Long id,
        String referenceCode,
        Long requesterAccountId,
        Long payerPersonId,
        String payerNameSnapshot,
        BigDecimal totalAmount,
        PaymentRequestStatus status,
        String qrPayload,
        BankTransferInfoResponse bankInfo,
        String transferContent,
        String accountantMessage,
        String residentBankRef,
        String residentNote,
        Instant expiresAt,
        Instant createdAt,
        Instant submittedAt,
        Long reviewedByAccountId,
        Instant reviewedAt,
        String reviewReason,
        Long approvedPaymentId,
        Long version,
        List<PaymentRequestItemResponse> items,
        PaymentStatus approvedPaymentStatus) {}

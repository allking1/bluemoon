package com.project.bluemoon.collection.service;

import com.project.bluemoon.collection.dto.request.ReceiptAllocationRequest;
import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;

/**
 * Tính SHA-256 xác định (canonical) cho payload ghi nhận thu để phát hiện xung đột
 * khi cùng {@code Idempotency-Key} bị gửi lại với dữ liệu khác (L-10).
 */
final class PaymentRequestHasher {
    private PaymentRequestHasher() {}

    static byte[] hash(RecordPaymentRequest request) {
        StringBuilder canonical = new StringBuilder(256);
        canonical.append("payerPersonId=").append(valueOrNull(request.payerPersonId())).append('\n');
        canonical.append("payerName=").append(trimOrNull(request.payerName())).append('\n');
        canonical.append("totalAmount=").append(request.totalAmount().stripTrailingZeros().toPlainString()).append('\n');
        canonical.append("paymentMethod=").append(request.paymentMethod().name()).append('\n');
        canonical.append("bankReference=").append(trimOrNull(request.bankReference())).append('\n');
        canonical.append("receivedAt=")
                .append(request.receivedAt() != null ? request.receivedAt().toString() : "<auto>")
                .append('\n');

        List<ReceiptAllocationRequest> sortedReceipts = request.receipts().stream()
                .sorted(Comparator
                        .comparing((ReceiptAllocationRequest r) -> r.purposeType().name())
                        .thenComparing(r -> r.invoiceLineId() == null ? Long.MIN_VALUE : r.invoiceLineId())
                        .thenComparing(r -> r.campaignId() == null ? Long.MIN_VALUE : r.campaignId())
                        .thenComparing(r -> r.householdId() == null ? Long.MIN_VALUE : r.householdId()))
                .toList();

        for (ReceiptAllocationRequest r : sortedReceipts) {
            canonical.append("receipt:")
                    .append(r.purposeType().name()).append('|')
                    .append(valueOrNull(r.invoiceLineId())).append('|')
                    .append(valueOrNull(r.campaignId())).append('|')
                    .append(valueOrNull(r.householdId())).append('|')
                    .append(r.amount().stripTrailingZeros().toPlainString())
                    .append('\n');
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    private static String valueOrNull(Object value) {
        return value == null ? "<null>" : value.toString();
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? "<null>" : value.trim();
    }
}

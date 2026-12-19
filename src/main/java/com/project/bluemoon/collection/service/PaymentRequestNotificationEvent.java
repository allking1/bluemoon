package com.project.bluemoon.collection.service;

import java.math.BigDecimal;

/**
 * Sự kiện thông báo liên quan đến yêu cầu thanh toán VietQR (gửi sau khi transaction commit).
 */
public record PaymentRequestNotificationEvent(
        EventType type,
        long requestId,
        String referenceCode,
        long payerPersonId,
        String payerName,
        BigDecimal totalAmount,
        String transferContent,
        String message) {

    public enum EventType {
        SUBMITTED,
        REJECTED
    }
}

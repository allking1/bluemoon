package com.project.bluemoon.billing.entity;

/**
 * Trạng thái thanh toán dẫn xuất từ tổng {@code paid_amount} so với tổng {@code amount} của hóa đơn.
 */
public enum InvoicePaymentStatus {
    UNPAID,
    PARTIALLY_PAID,
    PAID
}
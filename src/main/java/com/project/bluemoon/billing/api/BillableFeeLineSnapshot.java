package com.project.bluemoon.billing.api;

import java.math.BigDecimal;

/**
 * Snapshot read-only của một dòng hóa đơn đã phát hành đứng tên cư dân,
 * dùng cho {@code collection} kiểm tra và tạo yêu cầu thanh toán tự phục vụ.
 */
public record BillableFeeLineSnapshot(
        long invoiceId,
        String invoiceNumber,
        long invoiceLineId,
        long billedPersonId,
        String descriptionSnapshot,
        BigDecimal remainingAmount) {}

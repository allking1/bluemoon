package com.project.bluemoon.collection.service;

import com.project.bluemoon.collection.entity.PaymentMethod;
import java.math.BigDecimal;
import java.util.Set;

/**
 * Sự kiện nội bộ phát khi ghi nhận khoản thanh toán mới thành công để gửi thông báo In-App sau commit.
 */
record PaymentRecordedNotificationEvent(
        long paymentId,
        String paymentNumber,
        BigDecimal totalAmount,
        PaymentMethod paymentMethod,
        Set<Long> recipientPersonIds
) {}

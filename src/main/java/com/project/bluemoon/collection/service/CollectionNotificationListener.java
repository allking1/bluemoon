package com.project.bluemoon.collection.service;

import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lắng nghe sự kiện ghi nhận thanh toán sau khi transaction gốc commit và gửi thông báo qua NotificationPublisher.
 */
@Component
@ConditionalOnProperty(name = "bluemoon.notification.events.enabled", havingValue = "true", matchIfMissing = true)
public class CollectionNotificationListener {
    private static final Logger log = LoggerFactory.getLogger(CollectionNotificationListener.class);
    private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");

    private final NotificationPublisher notificationPublisher;
    private final AccountDirectory accountDirectory;

    public CollectionNotificationListener(
            NotificationPublisher notificationPublisher,
            AccountDirectory accountDirectory) {
        this.notificationPublisher = notificationPublisher;
        this.accountDirectory = accountDirectory;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPaymentRecorded(PaymentRecordedNotificationEvent event) {
        if (event.recipientPersonIds() == null || event.recipientPersonIds().isEmpty()) {
            return;
        }
        try {
            Map<Long, Long> accountByPerson =
                    accountDirectory.findActiveAccountIdsByPersonIds(event.recipientPersonIds());
            if (accountByPerson.isEmpty()) {
                return;
            }
            Set<Long> accountIds = new LinkedHashSet<>(accountByPerson.values());

            String methodText = event.paymentMethod() == PaymentMethod.BANK_TRANSFER
                    ? "Chuyển khoản"
                    : "Tiền mặt";
            String title = "Xác nhận ghi nhận thanh toán " + event.paymentNumber();
            String content = String.format(
                    "Phiếu thu %s với số tiền %s đồng (%s) đã được ghi nhận thành công.",
                    event.paymentNumber(),
                    formatVnd(event.totalAmount()),
                    methodText);

            notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.PAYMENT,
                    NotificationApiPriority.NORMAL,
                    title,
                    content,
                    accountIds,
                    "PAYMENT",
                    event.paymentId(),
                    "PAYMENT_RECORDED:" + event.paymentId()));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver payment notification for payment {}", event.paymentId(), ex);
        }
    }

    private static String formatVnd(BigDecimal amount) {
        BigDecimal safe = amount != null ? amount : BigDecimal.ZERO;
        return NumberFormat.getIntegerInstance(VI_LOCALE).format(safe);
    }
}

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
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

    @Async("afterCommitExecutor")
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

    @Async("afterCommitExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPaymentRequestEvent(PaymentRequestNotificationEvent event) {
        try {
            if (event.type() == PaymentRequestNotificationEvent.EventType.SUBMITTED) {
                List<Long> accountantIds =
                        accountDirectory.findActiveAccountIdsByRoleCodes(List.of("ACCOUNTANT"));
                if (accountantIds.isEmpty()) {
                    return;
                }
                String title = "Cư dân đã chuyển khoản " + event.referenceCode();
                String content = String.format(
                        "Cư dân %s vừa xác nhận chuyển khoản %s đồng (mã %s). Vui lòng đối chiếu sao kê và duyệt.",
                        event.payerName(),
                        formatVnd(event.totalAmount()),
                        event.referenceCode());
                notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                        NotificationApiCategory.PAYMENT,
                        NotificationApiPriority.NORMAL,
                        title,
                        content,
                        new LinkedHashSet<>(accountantIds),
                        "PAYMENT_REQUEST",
                        event.requestId(),
                        "PAYMENT_REQUEST_SUBMITTED:" + event.requestId()));
            } else if (event.type() == PaymentRequestNotificationEvent.EventType.REJECTED) {
                Map<Long, Long> accountByPerson =
                        accountDirectory.findActiveAccountIdsByPersonIds(Set.of(event.payerPersonId()));
                if (accountByPerson.isEmpty()) {
                    return;
                }
                String title = "Yêu cầu thanh toán " + event.referenceCode() + " bị từ chối";
                String content = String.format(
                        "Yêu cầu thanh toán %s (%s đồng) đã bị từ chối. Lý do: %s.",
                        event.referenceCode(),
                        formatVnd(event.totalAmount()),
                        event.message() != null ? event.message() : "Không khớp giao dịch");
                notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                        NotificationApiCategory.PAYMENT,
                        NotificationApiPriority.IMPORTANT,
                        title,
                        content,
                        new LinkedHashSet<>(accountByPerson.values()),
                        "PAYMENT_REQUEST",
                        event.requestId(),
                        "PAYMENT_REQUEST_REJECTED:" + event.requestId()));
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver payment request notification {}", event.requestId(), ex);
        }
    }

    private static String formatVnd(BigDecimal amount) {
        BigDecimal safe = amount != null ? amount : BigDecimal.ZERO;
        return NumberFormat.getIntegerInstance(VI_LOCALE).format(safe);
    }
}

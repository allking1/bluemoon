package com.project.bluemoon.billing.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * Lắng nghe sự kiện phát hành hóa đơn sau khi transaction gốc commit và gửi thông báo qua NotificationPublisher.
 */
@Component
@ConditionalOnProperty(name = "bluemoon.notification.events.enabled", havingValue = "true", matchIfMissing = true)
public class BillingNotificationListener {
    private static final Logger log = LoggerFactory.getLogger(BillingNotificationListener.class);
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");

    private final NotificationPublisher notificationPublisher;
    private final AccountDirectory accountDirectory;

    public BillingNotificationListener(
            NotificationPublisher notificationPublisher,
            AccountDirectory accountDirectory) {
        this.notificationPublisher = notificationPublisher;
        this.accountDirectory = accountDirectory;
    }

    @Async("afterCommitExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onInvoiceIssued(InvoiceIssuedNotificationEvent event) {
        try {
            Map<Long, Long> accountByPerson =
                    accountDirectory.findActiveAccountIdsByPersonIds(List.of(event.billedPersonId()));
            Long accountId = accountByPerson.get(event.billedPersonId());
            if (accountId == null) {
                return;
            }

            String title = "Thông báo phát hành hóa đơn kỳ " + event.billingMonth().format(MONTH_FMT);
            String content = String.format(
                    "Hóa đơn %s cho căn hộ %s (kỳ %s) đã được phát hành với tổng số tiền %s đồng. Hạn thanh toán: %s.",
                    event.invoiceNumber(),
                    event.unitCode(),
                    event.billingMonth().format(MONTH_FMT),
                    formatVnd(event.totalAmount()),
                    event.dueDate().format(DATE_FMT));

            notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.BILLING,
                    NotificationApiPriority.IMPORTANT,
                    title,
                    content,
                    List.of(accountId),
                    "INVOICE",
                    event.invoiceId(),
                    "INVOICE_ISSUED:" + event.invoiceId()));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver billing notification for invoice {}", event.invoiceId(), ex);
        }
    }

    private static String formatVnd(BigDecimal amount) {
        BigDecimal safe = amount != null ? amount : BigDecimal.ZERO;
        return NumberFormat.getIntegerInstance(VI_LOCALE).format(safe);
    }
}

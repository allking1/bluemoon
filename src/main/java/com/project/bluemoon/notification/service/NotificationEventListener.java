package com.project.bluemoon.notification.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.identity.api.VerificationApprovedEvent;
import com.project.bluemoon.identity.api.VerificationSubmittedEvent;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

/**
 * Lắng nghe sự kiện từ các module khác sau khi transaction gốc commit thành công.
 */
@Component
@ConditionalOnProperty(name = "bluemoon.notification.events.enabled", havingValue = "true", matchIfMissing = true)
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationSystemService systemService;
    private final AccountDirectory accountDirectory;

    public NotificationEventListener(
            NotificationSystemService systemService,
            AccountDirectory accountDirectory) {
        this.systemService = systemService;
        this.accountDirectory = accountDirectory;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onVerificationApproved(VerificationApprovedEvent event) {
        try {
            systemService.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.VERIFICATION,
                    NotificationApiPriority.IMPORTANT,
                    "Tài khoản đã được xác minh",
                    "Yêu cầu xác minh #" + event.requestId()
                            + " của bạn đã được phê duyệt. Tài khoản hiện đã kích hoạt đầy đủ chức năng.",
                    List.of(event.accountId()),
                    "VERIFICATION_REQUEST",
                    event.requestId(),
                    "VERIF_APPROVED:" + event.requestId()
            ));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver verification approved notification for request {}",
                    event.requestId(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onVerificationSubmitted(VerificationSubmittedEvent event) {
        try {
            List<Long> adminAccountIds = accountDirectory.findActiveAccountIdsByRoleCodes(List.of("ADMIN"));
            if (adminAccountIds.isEmpty()) {
                return;
            }
            systemService.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.VERIFICATION,
                    NotificationApiPriority.NORMAL,
                    "Có yêu cầu xác minh cư dân mới",
                    "Tài khoản #" + event.accountId() + " (" + event.claimedFullName()
                            + ") vừa gửi yêu cầu xác minh #" + event.requestId() + " đang chờ xét duyệt.",
                    adminAccountIds,
                    "VERIFICATION_REQUEST",
                    event.requestId(),
                    "VERIF_SUBMITTED:" + event.requestId()
            ));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver verification submitted notification for request {}",
                    event.requestId(), ex);
        }
    }
}

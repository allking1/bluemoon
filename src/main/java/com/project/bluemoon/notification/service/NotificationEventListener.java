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
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.project.bluemoon.residency.api.ParkingCardDecisionEvent;
import com.project.bluemoon.residency.api.ParkingCardRequestedEvent;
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

    @Async("afterCommitExecutor")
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

    @Async("afterCommitExecutor")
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

    @Async("afterCommitExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onParkingCardRequested(ParkingCardRequestedEvent event) {
        try {
            List<Long> managers = accountDirectory.findActiveAccountIdsByRoleCodes(List.of("MANAGER"));
            if (!managers.isEmpty()) {
                systemService.publishSystemNotification(new SystemNotificationCommand(
                        NotificationApiCategory.GENERAL, NotificationApiPriority.NORMAL,
                        "Có yêu cầu thẻ gửi xe mới",
                        "Hộ #" + event.householdId() + " đã gửi đơn #" + event.cardId()
                                + ". " + vehicleLabel(event.vehicleType()) + " " + event.licensePlate() + ".",
                        managers, "PARKING_CARD", event.cardId(), "PARKING_CARD_REQUESTED:" + event.cardId()));
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver parking card request notification for card {}", event.cardId(), ex);
        }
    }

    @Async("afterCommitExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onParkingCardDecision(ParkingCardDecisionEvent event) {
        try {
            String title = switch (event.decision()) {
                case APPROVED -> "Đã duyệt thẻ gửi xe";
                case REJECTED -> "Đã từ chối yêu cầu thẻ gửi xe";
                case REVOKED -> "Đã vô hiệu hóa thẻ gửi xe";
            };
            String detail = event.decision() == ParkingCardDecisionEvent.Decision.APPROVED
                    ? "Số thẻ " + event.cardNumber()
                    : (event.reason() != null && !event.reason().isBlank()
                            ? "Lý do " + event.reason()
                            : "Không nêu lý do");
            systemService.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.GENERAL, NotificationApiPriority.IMPORTANT, title,
                    vehicleLabel(event.vehicleType()) + " " + event.licensePlate() + ". " + detail,
                    List.of(event.requesterAccountId()), "PARKING_CARD", event.cardId(),
                    "PARKING_CARD_" + event.decision() + ":" + event.cardId()));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver parking card decision notification for card {}", event.cardId(), ex);
        }
    }

    private static String vehicleLabel(String type) {
        if ("MOTORBIKE".equals(type)) {
            return "Xe máy";
        }
        if ("CAR".equals(type)) {
            return "Ô tô";
        }
        return type != null ? type : "Phương tiện";
    }
}

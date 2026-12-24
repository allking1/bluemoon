package com.project.bluemoon.contribution.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import java.time.format.DateTimeFormatter;
import java.util.List;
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
 * Lắng nghe sự kiện mở đợt đóng góp tự nguyện sau khi transaction gốc commit và gửi thông báo qua NotificationPublisher.
 */
@Component
@ConditionalOnProperty(name = "bluemoon.notification.events.enabled", havingValue = "true", matchIfMissing = true)
public class ContributionNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(ContributionNotificationListener.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NotificationPublisher notificationPublisher;
    private final AccountDirectory accountDirectory;

    public ContributionNotificationListener(
            NotificationPublisher notificationPublisher,
            AccountDirectory accountDirectory) {
        this.notificationPublisher = notificationPublisher;
        this.accountDirectory = accountDirectory;
    }

    @Async("afterCommitExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onCampaignOpened(ContributionCampaignOpenedNotificationEvent event) {
        try {
            List<Long> recipientAccountIds = accountDirectory.findAllActiveAccountIds();
            if (recipientAccountIds == null || recipientAccountIds.isEmpty()) {
                return;
            }

            String title = "Thông báo mở đợt đóng góp tự nguyện: " + event.campaignName();
            String content = buildOpenedContent(event);

            notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                    NotificationApiCategory.CONTRIBUTION,
                    NotificationApiPriority.NORMAL,
                    title,
                    content,
                    recipientAccountIds,
                    "CONTRIBUTION_CAMPAIGN",
                    event.campaignId(),
                    "CONTRIB_CAMPAIGN_OPENED:" + event.campaignId()));
        } catch (RuntimeException ex) {
            log.warn("Failed to deliver contribution notification for campaign {}", event.campaignId(), ex);
        }
    }

    private static String buildOpenedContent(ContributionCampaignOpenedNotificationEvent event) {
        StringBuilder content = new StringBuilder();
        if (event.endsOn() != null) {
            // Campaign validity is half-open [startsOn, endsOn), so the last inclusive day is endsOn - 1.
            content.append(String.format(
                    "Đợt đóng góp tự nguyện \"%s\" (mã %s) đã mở tiếp nhận từ ngày %s đến hết ngày %s.",
                    event.campaignName(),
                    event.campaignCode(),
                    event.startsOn().format(DATE_FMT),
                    event.endsOn().minusDays(1).format(DATE_FMT)));
        } else {
            content.append(String.format(
                    "Đợt đóng góp tự nguyện \"%s\" (mã %s) đã mở tiếp nhận từ ngày %s (chưa ấn định ngày kết thúc).",
                    event.campaignName(),
                    event.campaignCode(),
                    event.startsOn().format(DATE_FMT)));
        }
        if (event.description() != null && !event.description().isBlank()) {
            content.append(" Nội dung: ").append(event.description().trim());
            if (!event.description().trim().endsWith(".")) {
                content.append('.');
            }
        }
        content.append(" Đóng góp hoàn toàn tự nguyện và không phát sinh công nợ bắt buộc.");
        return content.toString();
    }
}

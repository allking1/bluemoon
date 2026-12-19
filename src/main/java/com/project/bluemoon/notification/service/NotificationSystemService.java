package com.project.bluemoon.notification.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessage;
import com.project.bluemoon.notification.entity.NotificationMessageStatus;
import com.project.bluemoon.notification.entity.NotificationMessageTarget;
import com.project.bluemoon.notification.entity.NotificationPriority;
import com.project.bluemoon.notification.entity.NotificationRecipient;
import com.project.bluemoon.notification.entity.NotificationSourceType;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.repository.NotificationMessageRepository;
import com.project.bluemoon.notification.repository.NotificationMessageTargetRepository;
import com.project.bluemoon.notification.repository.NotificationRecipientRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Service nội bộ phát thông báo hệ thống tự động (kèm chống trùng theo {@code dedupKey}).
 */
@Service
public class NotificationSystemService {

    private final NotificationMessageRepository messageRepository;
    private final NotificationMessageTargetRepository targetRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final AccountDirectory accountDirectory;
    private final Clock clock;

    public NotificationSystemService(
            NotificationMessageRepository messageRepository,
            NotificationMessageTargetRepository targetRepository,
            NotificationRecipientRepository recipientRepository,
            AccountDirectory accountDirectory,
            Clock clock) {
        this.messageRepository = messageRepository;
        this.targetRepository = targetRepository;
        this.recipientRepository = recipientRepository;
        this.accountDirectory = accountDirectory;
        this.clock = clock;
    }

    @Transactional
    public int publishSystemNotification(SystemNotificationCommand command) {
        if (command == null
                || command.title() == null || command.title().isBlank()
                || command.content() == null || command.content().isBlank()
                || command.recipientAccountIds() == null || command.recipientAccountIds().isEmpty()) {
            return 0;
        }

        Set<Long> activeAccounts = accountDirectory.filterActiveAccountIds(command.recipientAccountIds());
        if (activeAccounts.isEmpty()) {
            return 0;
        }

        String dedupKey = normalizeDedupKey(command.dedupKey());
        Set<Long> alreadyDelivered = dedupKey == null
                ? Set.of()
                : Set.copyOf(recipientRepository.findRecipientAccountIdsByDedupKeyAndRecipientAccountIdIn(
                        dedupKey, activeAccounts));
        List<Long> eligibleAccounts = activeAccounts.stream()
                .sorted()
                .filter(accountId -> !alreadyDelivered.contains(accountId))
                .toList();

        if (eligibleAccounts.isEmpty()) {
            return 0;
        }

        String referenceType = normalizeOptional(command.referenceType(), 40);
        Long referenceId = referenceType != null ? command.referenceId() : null;

        Instant now = Instant.now(clock);
        NotificationMessage message = new NotificationMessage(
                NotificationSourceType.SYSTEM,
                toEntityCategory(command.category()),
                toEntityPriority(command.priority()),
                truncate(command.title().trim(), 200),
                command.content().trim(),
                NotificationTargetType.SPECIFIC_ACCOUNTS,
                null,
                referenceType,
                referenceId,
                NotificationMessageStatus.PUBLISHED,
                null,
                now
        );
        message.markPublished(null, now);
        NotificationMessage saved = messageRepository.saveAndFlush(message);

        List<NotificationMessageTarget> targets = eligibleAccounts.stream()
                .map(accountId -> new NotificationMessageTarget(saved, Long.toString(accountId)))
                .toList();
        targetRepository.saveAll(targets);

        List<NotificationRecipient> recipients = eligibleAccounts.stream()
                .map(accountId -> new NotificationRecipient(saved, accountId, dedupKey, now))
                .toList();
        recipientRepository.saveAllAndFlush(recipients);
        return recipients.size();
    }

    private static NotificationCategory toEntityCategory(NotificationApiCategory category) {
        if (category == null) {
            return NotificationCategory.GENERAL;
        }
        return NotificationCategory.valueOf(category.name());
    }

    private static NotificationPriority toEntityPriority(NotificationApiPriority priority) {
        if (priority == null) {
            return NotificationPriority.NORMAL;
        }
        return NotificationPriority.valueOf(priority.name());
    }

    private static String normalizeDedupKey(String raw) {
        return normalizeOptional(raw, 128);
    }

    private static String normalizeOptional(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return truncate(raw.trim(), maxLen);
    }

    private static String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}

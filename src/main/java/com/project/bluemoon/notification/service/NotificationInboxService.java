package com.project.bluemoon.notification.service;

import com.project.bluemoon.notification.dto.response.MyNotificationResponse;
import com.project.bluemoon.notification.dto.response.ReadAllResponse;
import com.project.bluemoon.notification.dto.response.UnreadCountResponse;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessage;
import com.project.bluemoon.notification.entity.NotificationRecipient;
import com.project.bluemoon.notification.repository.NotificationRecipientRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class NotificationInboxService {

    private static final Sort INBOX_SORT = Sort.by(
            Sort.Order.desc("deliveredAt"),
            Sort.Order.desc("id")
    );

    private final NotificationRecipientRepository recipientRepository;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public NotificationInboxService(
            NotificationRecipientRepository recipientRepository,
            CurrentAccount currentAccount,
            Clock clock) {
        this.recipientRepository = recipientRepository;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MyNotificationResponse> getMyNotifications(
            Boolean unreadOnly, NotificationCategory category, int page, int size) {
        long accountId = currentAccount.requireActive();
        Pageable pageable = NotificationPageRequests.of(page, size, INBOX_SORT);

        Boolean readFilter = null;
        if (unreadOnly != null) {
            readFilter = !unreadOnly;
        }

        Page<NotificationRecipient> result = recipientRepository.searchInbox(
                accountId, readFilter, category, pageable);
        return PageResponse.from(result, NotificationInboxService::toResponse);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getMyUnreadCount() {
        long accountId = currentAccount.requireActive();
        return new UnreadCountResponse(recipientRepository.countByRecipientAccountIdAndReadFalse(accountId));
    }

    @Transactional
    public MyNotificationResponse markAsRead(long recipientId) {
        long accountId = currentAccount.requireActive();
        NotificationRecipient recipient = recipientRepository
                .findByIdAndRecipientAccountIdWithMessage(recipientId, accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "id", recipientId));

        if (!recipient.isRead()) {
            recipient.markRead(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
            recipient = recipientRepository.save(recipient);
        }
        return toResponse(recipient);
    }

    @Transactional
    public ReadAllResponse markAllAsRead() {
        long accountId = currentAccount.requireActive();
        int marked = recipientRepository.markAllReadByAccountId(
                accountId, Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
        return new ReadAllResponse(marked);
    }

    private static MyNotificationResponse toResponse(NotificationRecipient recipient) {
        NotificationMessage message = recipient.getMessage();
        return new MyNotificationResponse(
                recipient.getId(),
                message.getId(),
                message.getSourceType(),
                message.getCategory(),
                message.getPriority(),
                message.getTitle(),
                message.getContent(),
                message.getReferenceType(),
                message.getReferenceId(),
                recipient.isRead(),
                recipient.getReadAt(),
                recipient.getDeliveredAt()
        );
    }
}

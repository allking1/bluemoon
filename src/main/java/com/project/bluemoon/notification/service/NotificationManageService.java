package com.project.bluemoon.notification.service;

import com.project.bluemoon.notification.dto.request.CreateNotificationRequest;
import com.project.bluemoon.notification.dto.request.UpdateNotificationRequest;
import com.project.bluemoon.notification.dto.response.NotificationManageResponse;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessage;
import com.project.bluemoon.notification.entity.NotificationMessageStatus;
import com.project.bluemoon.notification.entity.NotificationMessageTarget;
import com.project.bluemoon.notification.entity.NotificationRecipient;
import com.project.bluemoon.notification.entity.NotificationSourceType;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.repository.NotificationMessageRepository;
import com.project.bluemoon.notification.repository.NotificationMessageTargetRepository;
import com.project.bluemoon.notification.repository.NotificationRecipientRepository;
import com.project.bluemoon.notification.repository.NotificationRecipientRepository.MessageDeliverySummaryProjection;
import com.project.bluemoon.notification.service.NotificationTargetValidator.NormalizedTarget;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class NotificationManageService {

    private static final String[] MANAGE_ROLES = {"ADMIN", "MANAGER", "ACCOUNTANT"};
    private static final Sort MANAGE_SORT = Sort.by(
            Sort.Order.desc("createdAt"),
            Sort.Order.desc("id")
    );

    private final NotificationMessageRepository messageRepository;
    private final NotificationMessageTargetRepository targetRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationRecipientResolver recipientResolver;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public NotificationManageService(
            NotificationMessageRepository messageRepository,
            NotificationMessageTargetRepository targetRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationRecipientResolver recipientResolver,
            CurrentAccount currentAccount,
            Clock clock) {
        this.messageRepository = messageRepository;
        this.targetRepository = targetRepository;
        this.recipientRepository = recipientRepository;
        this.recipientResolver = recipientResolver;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    @Transactional
    public NotificationManageResponse create(CreateNotificationRequest request) {
        long actorAccountId = currentAccount.requireActive(MANAGE_ROLES);
        NormalizedTarget normalized = NotificationTargetValidator.validateAndNormalize(
                request.targetType(),
                request.unitAudience(),
                request.targetValues(),
                request.referenceType(),
                request.referenceId()
        );

        Instant now = Instant.now(clock);
        NotificationMessage message = new NotificationMessage(
                NotificationSourceType.MANUAL,
                request.category(),
                request.priority(),
                request.title().trim(),
                request.content().trim(),
                request.targetType(),
                normalized.unitAudience(),
                normalized.referenceType(),
                request.referenceId(),
                NotificationMessageStatus.DRAFT,
                actorAccountId,
                now
        );
        NotificationMessage saved = messageRepository.saveAndFlush(message);
        saveTargets(saved, normalized.targetValues());

        if (request.publishImmediately()) {
            long recipientCount = publishInternal(saved, normalized.targetValues(), actorAccountId, now);
            return toResponse(saved, normalized.targetValues(), recipientCount, 0L);
        }

        return toResponse(saved, normalized.targetValues(), 0L, 0L);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationManageResponse> list(
            NotificationMessageStatus status,
            NotificationCategory category,
            NotificationSourceType sourceType,
            NotificationTargetType targetType,
            int page,
            int size) {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount(MANAGE_ROLES);
        Set<NotificationCategory> allowedSystemCategories = allowedSystemCategoriesFor(actor);
        boolean allowParkingSystem = actor.hasRole("MANAGER");
        Pageable pageable = NotificationPageRequests.of(page, size, MANAGE_SORT);
        Page<Long> idPage = messageRepository.searchIds(
                status,
                category,
                sourceType,
                targetType,
                allowedSystemCategories,
                allowParkingSystem,
                pageable);
        if (idPage.isEmpty()) {
            return new PageResponse<>(
                    List.of(),
                    idPage.getNumber(),
                    idPage.getSize(),
                    idPage.getTotalElements(),
                    idPage.getTotalPages()
            );
        }

        List<Long> ids = idPage.getContent();
        Map<Long, NotificationMessage> messagesById = messageRepository.findAllByIdIn(ids).stream()
                .collect(Collectors.toMap(NotificationMessage::getId, Function.identity()));

        Map<Long, List<String>> targetsByMsgId = new HashMap<>();
        for (NotificationMessageTarget target : targetRepository.findByMessageIdInOrderByIdAsc(ids)) {
            targetsByMsgId.computeIfAbsent(target.getMessage().getId(), k -> new ArrayList<>())
                    .add(target.getTargetValue());
        }

        Map<Long, MessageDeliverySummaryProjection> summaryByMsgId = recipientRepository
                .summarizeByMessageIds(ids).stream()
                .collect(Collectors.toMap(MessageDeliverySummaryProjection::getMessageId, Function.identity()));

        List<NotificationManageResponse> items = ids.stream()
                .map(messagesById::get)
                .filter(Objects::nonNull)
                .map(msg -> {
                    List<String> targets = List.copyOf(targetsByMsgId.getOrDefault(msg.getId(), List.of()));
                    MessageDeliverySummaryProjection summary = summaryByMsgId.get(msg.getId());
                    long recipientCount = summary != null && summary.getRecipientCount() != null
                            ? summary.getRecipientCount()
                            : 0L;
                    long readCount = summary != null && summary.getReadCount() != null
                            ? summary.getReadCount()
                            : 0L;
                    return toResponse(msg, targets, recipientCount, readCount);
                })
                .toList();

        return new PageResponse<>(
                items,
                idPage.getNumber(),
                idPage.getSize(),
                idPage.getTotalElements(),
                idPage.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public NotificationManageResponse get(long messageId) {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount(MANAGE_ROLES);
        NotificationMessage message = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "id", messageId));
        if (!canViewSystemMessage(actor, message)) {
            throw new AccessDeniedException("Bạn không có quyền xem thông báo hệ thống này");
        }
        return loadSingleResponse(message);
    }

    private Set<NotificationCategory> allowedSystemCategoriesFor(CurrentAccount.ActiveAccount actor) {
        EnumSet<NotificationCategory> allowed = EnumSet.noneOf(NotificationCategory.class);
        if (actor.hasRole("ADMIN")) {
            allowed.add(NotificationCategory.VERIFICATION);
        }
        if (actor.hasRole("MANAGER")) {
            allowed.add(NotificationCategory.GENERAL);
            allowed.add(NotificationCategory.MAINTENANCE);
            allowed.add(NotificationCategory.BILLING);
            allowed.add(NotificationCategory.PAYMENT);
            allowed.add(NotificationCategory.CONTRIBUTION);
        }
        if (actor.hasRole("ACCOUNTANT")) {
            allowed.add(NotificationCategory.BILLING);
            allowed.add(NotificationCategory.PAYMENT);
            allowed.add(NotificationCategory.CONTRIBUTION);
        }
        return allowed;
    }

    private boolean canViewSystemMessage(CurrentAccount.ActiveAccount actor, NotificationMessage message) {
        if (message.getSourceType() != NotificationSourceType.SYSTEM) {
            return true;
        }
        if ("PARKING_CARD".equals(message.getReferenceType()) && !actor.hasRole("MANAGER")) {
            return false;
        }
        return allowedSystemCategoriesFor(actor).contains(message.getCategory());
    }

    @Transactional
    public NotificationManageResponse updateDraft(long messageId, UpdateNotificationRequest request) {
        currentAccount.requireActive(MANAGE_ROLES);
        NotificationMessage message = messageRepository.findByIdWithLock(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "id", messageId));

        if (message.getStatus() != NotificationMessageStatus.DRAFT) {
            throw new ConflictException(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED,
                    "Published notification cannot be modified");
        }
        if (!message.getVersion().equals(request.version())) {
            throw new ConflictException(NotificationErrors.NOTIFICATION_VERSION_CONFLICT,
                    "Notification draft version conflict");
        }

        NormalizedTarget normalized = NotificationTargetValidator.validateAndNormalize(
                request.targetType(),
                request.unitAudience(),
                request.targetValues(),
                request.referenceType(),
                request.referenceId()
        );

        message.setTitle(request.title().trim());
        message.setContent(request.content().trim());
        message.setCategory(request.category());
        message.setPriority(request.priority());
        message.setTargetType(request.targetType());
        message.setUnitAudience(normalized.unitAudience());
        message.setReferenceType(normalized.referenceType());
        message.setReferenceId(request.referenceId());

        NotificationMessage saved = messageRepository.saveAndFlush(message);
        targetRepository.deleteByMessageId(saved.getId());
        saveTargets(saved, normalized.targetValues());

        return toResponse(saved, normalized.targetValues(), 0L, 0L);
    }

    @Transactional
    public NotificationManageResponse publish(long messageId) {
        long actorAccountId = currentAccount.requireActive(MANAGE_ROLES);
        NotificationMessage message = messageRepository.findByIdWithLock(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "id", messageId));

        if (message.getStatus() != NotificationMessageStatus.DRAFT) {
            throw new ConflictException(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED,
                    "Notification has already been published");
        }

        List<String> targetValues = targetRepository.findByMessageIdOrderByIdAsc(message.getId()).stream()
                .map(NotificationMessageTarget::getTargetValue)
                .toList();

        Instant now = Instant.now(clock);
        long recipientCount = publishInternal(message, targetValues, actorAccountId, now);
        return toResponse(message, targetValues, recipientCount, 0L);
    }

    @Transactional
    public void deleteDraft(long messageId) {
        currentAccount.requireActive(MANAGE_ROLES);
        NotificationMessage message = messageRepository.findByIdWithLock(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "id", messageId));

        if (message.getStatus() != NotificationMessageStatus.DRAFT) {
            throw new ConflictException(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED,
                    "Published notification cannot be deleted");
        }

        targetRepository.deleteByMessageId(message.getId());
        messageRepository.delete(message);
    }

    private long publishInternal(
            NotificationMessage message,
            List<String> targetValues,
            long actorAccountId,
            Instant publishedAt) {
        Set<Long> recipientAccountIds = recipientResolver.resolveRecipientAccountIds(
                message.getTargetType(), message.getUnitAudience(), targetValues);

        if (recipientAccountIds.isEmpty()) {
            throw new ConflictException(NotificationErrors.NOTIFICATION_EMPTY_RECIPIENTS,
                    "No eligible active recipient accounts matched the target criteria");
        }

        message.markPublished(actorAccountId, publishedAt);
        messageRepository.saveAndFlush(message);

        List<NotificationRecipient> recipients = recipientAccountIds.stream()
                .sorted()
                .map(accountId -> new NotificationRecipient(message, accountId, null, publishedAt))
                .toList();
        recipientRepository.saveAll(recipients);
        return recipients.size();
    }

    private void saveTargets(NotificationMessage message, List<String> targetValues) {
        if (targetValues.isEmpty()) {
            return;
        }
        List<NotificationMessageTarget> entities = targetValues.stream()
                .map(val -> new NotificationMessageTarget(message, val))
                .toList();
        targetRepository.saveAll(entities);
    }

    private NotificationManageResponse loadSingleResponse(NotificationMessage message) {
        List<String> targets = targetRepository.findByMessageIdOrderByIdAsc(message.getId()).stream()
                .map(NotificationMessageTarget::getTargetValue)
                .toList();
        List<MessageDeliverySummaryProjection> summaries = recipientRepository
                .summarizeByMessageIds(List.of(message.getId()));
        long recipientCount = 0L;
        long readCount = 0L;
        if (!summaries.isEmpty()) {
            MessageDeliverySummaryProjection summary = summaries.get(0);
            recipientCount = summary.getRecipientCount() != null ? summary.getRecipientCount() : 0L;
            readCount = summary.getReadCount() != null ? summary.getReadCount() : 0L;
        }
        return toResponse(message, targets, recipientCount, readCount);
    }

    private static NotificationManageResponse toResponse(
            NotificationMessage message,
            List<String> targetValues,
            long recipientCount,
            long readCount) {
        return new NotificationManageResponse(
                message.getId(),
                message.getSourceType(),
                message.getCategory(),
                message.getPriority(),
                message.getTitle(),
                message.getContent(),
                message.getTargetType(),
                message.getUnitAudience(),
                targetValues,
                message.getReferenceType(),
                message.getReferenceId(),
                message.getStatus(),
                message.getCreatedByAccountId(),
                message.getPublishedByAccountId(),
                message.getPublishedAt(),
                message.getCreatedAt(),
                message.getVersion(),
                recipientCount,
                readCount
        );
    }
}

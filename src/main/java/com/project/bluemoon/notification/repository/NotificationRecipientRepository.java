package com.project.bluemoon.notification.repository;

import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationRecipient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationRecipientRepository extends JpaRepository<NotificationRecipient, Long> {

    @Query(
            value = """
                    SELECT r FROM NotificationRecipient r
                    JOIN FETCH r.message m
                    WHERE r.recipientAccountId = :accountId
                      AND (:readFilter IS NULL OR r.read = :readFilter)
                      AND (:category IS NULL OR m.category = :category)
                    """,
            countQuery = """
                    SELECT COUNT(r) FROM NotificationRecipient r
                    JOIN r.message m
                    WHERE r.recipientAccountId = :accountId
                      AND (:readFilter IS NULL OR r.read = :readFilter)
                      AND (:category IS NULL OR m.category = :category)
                    """)
    Page<NotificationRecipient> searchInbox(
            @Param("accountId") Long accountId,
            @Param("readFilter") Boolean readFilter,
            @Param("category") NotificationCategory category,
            Pageable pageable);

    long countByRecipientAccountIdAndReadFalse(Long recipientAccountId);

    @Query("""
            SELECT r FROM NotificationRecipient r
            JOIN FETCH r.message
            WHERE r.id = :recipientId
              AND r.recipientAccountId = :accountId
            """)
    Optional<NotificationRecipient> findByIdAndRecipientAccountIdWithMessage(
            @Param("recipientId") Long recipientId,
            @Param("accountId") Long accountId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE NotificationRecipient r
            SET r.read = true, r.readAt = :readAt
            WHERE r.recipientAccountId = :accountId
              AND r.read = false
            """)
    int markAllReadByAccountId(
            @Param("accountId") Long accountId,
            @Param("readAt") Instant readAt);

    boolean existsByRecipientAccountIdAndDedupKey(Long recipientAccountId, String dedupKey);

    @Query("""
            SELECT r.recipientAccountId FROM NotificationRecipient r
            WHERE r.dedupKey = :dedupKey
              AND r.recipientAccountId IN :accountIds
            """)
    List<Long> findRecipientAccountIdsByDedupKeyAndRecipientAccountIdIn(
            @Param("dedupKey") String dedupKey,
            @Param("accountIds") Collection<Long> accountIds);

    @Query("""
            SELECT r.message.id AS messageId,
                   COUNT(r) AS recipientCount,
                   SUM(CASE WHEN r.read = true THEN 1L ELSE 0L END) AS readCount
            FROM NotificationRecipient r
            WHERE r.message.id IN :messageIds
            GROUP BY r.message.id
            """)
    List<MessageDeliverySummaryProjection> summarizeByMessageIds(@Param("messageIds") Collection<Long> messageIds);

    interface MessageDeliverySummaryProjection {
        Long getMessageId();

        Long getRecipientCount();

        Long getReadCount();
    }
}

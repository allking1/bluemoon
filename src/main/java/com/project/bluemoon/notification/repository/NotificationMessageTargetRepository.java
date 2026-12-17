package com.project.bluemoon.notification.repository;

import com.project.bluemoon.notification.entity.NotificationMessageTarget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface NotificationMessageTargetRepository extends JpaRepository<NotificationMessageTarget, Long> {

    @Query("SELECT t FROM NotificationMessageTarget t WHERE t.message.id = :messageId ORDER BY t.id ASC")
    List<NotificationMessageTarget> findByMessageIdOrderByIdAsc(@Param("messageId") Long messageId);

    @Query("SELECT t FROM NotificationMessageTarget t WHERE t.message.id IN :messageIds ORDER BY t.id ASC")
    List<NotificationMessageTarget> findByMessageIdInOrderByIdAsc(@Param("messageIds") Collection<Long> messageIds);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM NotificationMessageTarget t WHERE t.message.id = :messageId")
    void deleteByMessageId(@Param("messageId") Long messageId);
}

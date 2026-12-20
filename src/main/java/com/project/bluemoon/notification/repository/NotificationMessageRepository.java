package com.project.bluemoon.notification.repository;

import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessage;
import com.project.bluemoon.notification.entity.NotificationMessageStatus;
import com.project.bluemoon.notification.entity.NotificationSourceType;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationMessageRepository extends JpaRepository<NotificationMessage, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM NotificationMessage m WHERE m.id = :messageId")
    Optional<NotificationMessage> findByIdWithLock(@Param("messageId") Long messageId);

    @Query("""
            SELECT m.id FROM NotificationMessage m
            WHERE (:status IS NULL OR m.status = :status)
              AND (:category IS NULL OR m.category = :category)
              AND (:sourceType IS NULL OR m.sourceType = :sourceType)
              AND (:targetType IS NULL OR m.targetType = :targetType)
              AND (
                    m.sourceType = com.project.bluemoon.notification.entity.NotificationSourceType.MANUAL
                    OR (
                        m.category IN :allowedSystemCategories
                        AND (:allowParkingSystem = true OR m.referenceType IS NULL OR m.referenceType <> 'PARKING_CARD')
                    )
              )
            """)
    Page<Long> searchIds(
            @Param("status") NotificationMessageStatus status,
            @Param("category") NotificationCategory category,
            @Param("sourceType") NotificationSourceType sourceType,
            @Param("targetType") NotificationTargetType targetType,
            @Param("allowedSystemCategories") Collection<NotificationCategory> allowedSystemCategories,
            @Param("allowParkingSystem") boolean allowParkingSystem,
            Pageable pageable);

    List<NotificationMessage> findAllByIdIn(Collection<Long> ids);
}

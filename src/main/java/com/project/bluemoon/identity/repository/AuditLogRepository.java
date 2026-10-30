package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Page<AuditLog> findByEntityTypeAndEntityIdOrderByOccurredAtDesc(
            String entityType, Long entityId, Pageable pageable);

    Page<AuditLog> findByActorAccountIdOrderByOccurredAtDesc(
            Long actorAccountId, Pageable pageable);
}

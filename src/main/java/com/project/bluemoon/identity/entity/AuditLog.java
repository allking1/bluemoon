package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * Entity lưu vết thao tác bảo mật và quản trị nghiệp vụ.
 * Bảng: audit_log
 */
@Entity
@Table(
    name = "audit_log",
    indexes = {
        @Index(name = "ix_audit_entity", columnList = "entity_type, entity_id, occurred_at"),
        @Index(name = "ix_audit_actor_time", columnList = "actor_account_id, occurred_at")
    }
)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_account_id")
    private UserAccount actorAccount;

    @Column(name = "action_code", nullable = false, length = 64)
    private String actionCode;

    @Column(name = "entity_type", nullable = false, length = 64)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    public AuditLog() {}

    public AuditLog(UserAccount actorAccount, String actionCode, String entityType, Long entityId, String reason) {
        this.actorAccount = actorAccount;
        this.actionCode = actionCode;
        this.entityType = entityType;
        this.entityId = entityId;
        this.reason = reason;
        this.occurredAt = Instant.now();
    }

    public AuditLog(UserAccount actorAccount, String actionCode, String entityType, Long entityId, String reason, Instant occurredAt) {
        this.actorAccount = actorAccount;
        this.actionCode = actionCode;
        this.entityType = entityType;
        this.entityId = entityId;
        this.reason = reason;
        this.occurredAt = occurredAt != null ? occurredAt : Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.occurredAt == null) {
            this.occurredAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UserAccount getActorAccount() {
        return actorAccount;
    }

    public void setActorAccount(UserAccount actorAccount) {
        this.actorAccount = actorAccount;
    }

    public String getActionCode() {
        return actionCode;
    }

    public void setActionCode(String actionCode) {
        this.actionCode = actionCode;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public Long getEntityId() {
        return entityId;
    }

    public void setEntityId(Long entityId) {
        this.entityId = entityId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AuditLog auditLog = (AuditLog) o;
        return id != null && id.equals(auditLog.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

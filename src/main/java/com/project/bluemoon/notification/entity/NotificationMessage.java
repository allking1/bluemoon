package com.project.bluemoon.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;

/**
 * Nội dung gốc của một thông báo (thủ công từ BQL hoặc tự động từ hệ thống).
 * Bảng: notification_message
 */
@Entity
@Table(
    name = "notification_message",
    indexes = {
        @Index(name = "ix_notif_msg_manage", columnList = "status, category, created_at, message_id")
    }
)
public class NotificationMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "message_id", nullable = false, updatable = false)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 16)
    private NotificationSourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 24)
    private NotificationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 16)
    private NotificationPriority priority;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 24)
    private NotificationTargetType targetType;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_audience", length = 24)
    private NotificationUnitAudience unitAudience;

    @Column(name = "reference_type", length = 40)
    private String referenceType;

    @Column(name = "reference_id")
    private Long referenceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private NotificationMessageStatus status;

    @Column(name = "created_by_account_id")
    private Long createdByAccountId;

    @Column(name = "published_by_account_id")
    private Long publishedByAccountId;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    public NotificationMessage() {}

    public NotificationMessage(
            NotificationSourceType sourceType,
            NotificationCategory category,
            NotificationPriority priority,
            String title,
            String content,
            NotificationTargetType targetType,
            NotificationUnitAudience unitAudience,
            String referenceType,
            Long referenceId,
            NotificationMessageStatus status,
            Long createdByAccountId,
            Instant createdAt) {
        this.sourceType = sourceType;
        this.category = category;
        this.priority = priority;
        this.title = title;
        this.content = content;
        this.targetType = targetType;
        this.unitAudience = unitAudience;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.status = status;
        this.createdByAccountId = createdByAccountId;
        this.createdAt = createdAt;
        this.version = 0L;
    }

    public void markPublished(Long publisherAccountId, Instant publishedAt) {
        this.status = NotificationMessageStatus.PUBLISHED;
        this.publishedByAccountId = publisherAccountId;
        this.publishedAt = publishedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public NotificationSourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(NotificationSourceType sourceType) {
        this.sourceType = sourceType;
    }

    public NotificationCategory getCategory() {
        return category;
    }

    public void setCategory(NotificationCategory category) {
        this.category = category;
    }

    public NotificationPriority getPriority() {
        return priority;
    }

    public void setPriority(NotificationPriority priority) {
        this.priority = priority;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public NotificationTargetType getTargetType() {
        return targetType;
    }

    public void setTargetType(NotificationTargetType targetType) {
        this.targetType = targetType;
    }

    public NotificationUnitAudience getUnitAudience() {
        return unitAudience;
    }

    public void setUnitAudience(NotificationUnitAudience unitAudience) {
        this.unitAudience = unitAudience;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public void setReferenceType(String referenceType) {
        this.referenceType = referenceType;
    }

    public Long getReferenceId() {
        return referenceId;
    }

    public void setReferenceId(Long referenceId) {
        this.referenceId = referenceId;
    }

    public NotificationMessageStatus getStatus() {
        return status;
    }

    public void setStatus(NotificationMessageStatus status) {
        this.status = status;
    }

    public Long getCreatedByAccountId() {
        return createdByAccountId;
    }

    public void setCreatedByAccountId(Long createdByAccountId) {
        this.createdByAccountId = createdByAccountId;
    }

    public Long getPublishedByAccountId() {
        return publishedByAccountId;
    }

    public void setPublishedByAccountId(Long publishedByAccountId) {
        this.publishedByAccountId = publishedByAccountId;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NotificationMessage other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

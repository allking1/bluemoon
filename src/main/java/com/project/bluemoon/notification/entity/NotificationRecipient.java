package com.project.bluemoon.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

/**
 * Bản ghi hộp thư cá nhân của một tài khoản nhận thông báo.
 * Bảng: notification_recipient
 */
@Entity
@Table(
    name = "notification_recipient",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_notif_recipient_msg", columnNames = {"message_id", "recipient_account_id"}),
        @UniqueConstraint(name = "uq_notif_recipient_dedup", columnNames = {"recipient_account_id", "dedup_key"})
    },
    indexes = {
        @Index(name = "ix_notif_inbox", columnList = "recipient_account_id, is_read, delivered_at, recipient_id")
    }
)
public class NotificationRecipient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "recipient_id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false, updatable = false)
    private NotificationMessage message;

    @Column(name = "recipient_account_id", nullable = false, updatable = false)
    private Long recipientAccountId;

    @Column(name = "dedup_key", length = 128, updatable = false)
    private String dedupKey;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "delivered_at", nullable = false, updatable = false)
    private Instant deliveredAt;

    public NotificationRecipient() {}

    public NotificationRecipient(
            NotificationMessage message,
            Long recipientAccountId,
            String dedupKey,
            Instant deliveredAt) {
        this.message = message;
        this.recipientAccountId = recipientAccountId;
        this.dedupKey = dedupKey;
        this.read = false;
        this.readAt = null;
        this.deliveredAt = deliveredAt;
    }

    public boolean markRead(Instant readAt) {
        if (this.read) {
            return false;
        }
        this.read = true;
        this.readAt = readAt;
        return true;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public NotificationMessage getMessage() {
        return message;
    }

    public void setMessage(NotificationMessage message) {
        this.message = message;
    }

    public Long getRecipientAccountId() {
        return recipientAccountId;
    }

    public void setRecipientAccountId(Long recipientAccountId) {
        this.recipientAccountId = recipientAccountId;
    }

    public String getDedupKey() {
        return dedupKey;
    }

    public void setDedupKey(String dedupKey) {
        this.dedupKey = dedupKey;
    }

    public boolean isRead() {
        return read;
    }

    public void setRead(boolean read) {
        this.read = read;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public void setReadAt(Instant readAt) {
        this.readAt = readAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(Instant deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NotificationRecipient other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

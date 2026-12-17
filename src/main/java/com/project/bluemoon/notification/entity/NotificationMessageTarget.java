package com.project.bluemoon.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.Objects;

/**
 * Giá trị bộ lọc đối tượng gửi gắn với một {@link NotificationMessage}.
 * Bảng: notification_message_target
 */
@Entity
@Table(
    name = "notification_message_target",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_notif_target_val", columnNames = {"message_id", "target_value"})
    }
)
public class NotificationMessageTarget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "target_id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false, updatable = false)
    private NotificationMessage message;

    @Column(name = "target_value", nullable = false, length = 64)
    private String targetValue;

    public NotificationMessageTarget() {}

    public NotificationMessageTarget(NotificationMessage message, String targetValue) {
        this.message = message;
        this.targetValue = targetValue;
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

    public String getTargetValue() {
        return targetValue;
    }

    public void setTargetValue(String targetValue) {
        this.targetValue = targetValue;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NotificationMessageTarget other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

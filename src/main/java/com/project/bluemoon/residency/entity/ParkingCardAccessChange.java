package com.project.bluemoon.residency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "parking_card_access_change")
public class ParkingCardAccessChange {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "change_id")
    private Long id;

    @Column(name = "card_id", nullable = false)
    private Long cardId;

    @Column(name = "suspended", nullable = false)
    private boolean suspended;

    @Column(name = "actor_account_id", nullable = false)
    private Long actorAccountId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "reason", nullable = false)
    private String reason;

    protected ParkingCardAccessChange() {}

    public ParkingCardAccessChange(long cardId, boolean suspended, long actorAccountId, Instant recordedAt, String reason) {
        this.cardId = cardId;
        this.suspended = suspended;
        this.actorAccountId = actorAccountId;
        this.recordedAt = recordedAt;
        this.reason = reason;
    }

    public Long getId() { return id; }
    public boolean isSuspended() { return suspended; }
    public Long getActorAccountId() { return actorAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public String getReason() { return reason; }
}

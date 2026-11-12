package com.project.bluemoon.residency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "household_occupancy_change")
public class HouseholdOccupancyChange {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "change_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 16)
    private OccupancyChangeType type;

    @Column(name = "effective_on", nullable = false)
    private LocalDate effectiveOn;

    @Column(name = "source_occupancy_id")
    private Long sourceOccupancyId;

    @Column(name = "target_occupancy_id")
    private Long targetOccupancyId;

    @Column(name = "recorded_by_account_id", nullable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "cancelled_by_account_id")
    private Long cancelledByAccountId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected HouseholdOccupancyChange() {}

    public HouseholdOccupancyChange(Household household, OccupancyChangeType type,
                                    LocalDate effectiveOn, Long sourceOccupancyId,
                                    Long targetOccupancyId, long actorId, Instant recordedAt) {
        this.household = household;
        this.type = type;
        this.effectiveOn = effectiveOn;
        this.sourceOccupancyId = sourceOccupancyId;
        this.targetOccupancyId = targetOccupancyId;
        this.recordedByAccountId = actorId;
        this.recordedAt = recordedAt;
    }

    public void setTargetOccupancyId(Long targetOccupancyId) { this.targetOccupancyId = targetOccupancyId; }
    public void cancel(long actorId, Instant at) {
        this.cancelledByAccountId = actorId;
        this.cancelledAt = at;
    }
    public Long getId() { return id; }
    public Household getHousehold() { return household; }
    public OccupancyChangeType getType() { return type; }
    public LocalDate getEffectiveOn() { return effectiveOn; }
    public Long getSourceOccupancyId() { return sourceOccupancyId; }
    public Long getTargetOccupancyId() { return targetOccupancyId; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getCancelledByAccountId() { return cancelledByAccountId; }
    public Instant getCancelledAt() { return cancelledAt; }
}

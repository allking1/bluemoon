package com.project.bluemoon.residency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "household_occupancy")
public class HouseholdOccupancy {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "occupancy_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "unit_id", nullable = false)
    private Long unitId;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "recorded_by_account_id", nullable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "ended_by_account_id")
    private Long endedByAccountId;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "origin_change_id")
    private Long originChangeId;

    @Column(name = "ended_by_change_id")
    private Long endedByChangeId;

    protected HouseholdOccupancy() {}

    public HouseholdOccupancy(Household household, Long unitId, LocalDate validFrom,
                              long actorId, Instant recordedAt) {
        this.household = household;
        this.unitId = unitId;
        this.validFrom = validFrom;
        this.recordedByAccountId = actorId;
        this.recordedAt = recordedAt;
    }

    public void end(LocalDate on, long actorId, Instant at) {
        this.validTo = on;
        this.endedByAccountId = actorId;
        this.endedAt = at;
    }

    public void setEndedByChangeId(Long changeId) { this.endedByChangeId = changeId; }

    public void reopen() {
        this.validTo = null;
        this.endedByAccountId = null;
        this.endedAt = null;
        this.endedByChangeId = null;
    }

    public void setOriginChangeId(Long changeId) { this.originChangeId = changeId; }
    public Long getId() { return id; }
    public Household getHousehold() { return household; }
    public Long getUnitId() { return unitId; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getOriginChangeId() { return originChangeId; }
    public Long getEndedByChangeId() { return endedByChangeId; }
}

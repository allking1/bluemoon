package com.project.bluemoon.property.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "unit_ownership")
public class UnitOwnershipEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ownership_id")
    private Long id;

    @Column(name = "unit_id", nullable = false, updatable = false)
    private Long unitId;

    @Column(name = "owner_person_id", nullable = false, updatable = false)
    private Long ownerPersonId;

    @Column(name = "share_percentage", precision = 5, scale = 2)
    private BigDecimal sharePercentage;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "recorded_by_account_id", nullable = false, updatable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "closed_by_account_id")
    private Long closedByAccountId;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected UnitOwnershipEntity() {}

    public UnitOwnershipEntity(
            Long unitId,
            Long ownerPersonId,
            BigDecimal sharePercentage,
            LocalDate validFrom,
            LocalDate validTo,
            Long recordedByAccountId,
            Instant recordedAt) {
        if (validTo != null && !validTo.isAfter(validFrom)) {
            throw new IllegalArgumentException("validTo must be after validFrom");
        }
        this.unitId = unitId;
        this.ownerPersonId = ownerPersonId;
        this.sharePercentage = sharePercentage;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
    }

    public void closeAt(LocalDate endDate, long actorAccountId, Instant closedAt) {
        if (endDate == null || !endDate.isAfter(this.validFrom)) {
            throw new IllegalArgumentException("End date must be strictly after validFrom");
        }
        if (this.validTo != null && !endDate.isBefore(this.validTo)) {
            throw new IllegalStateException("Ownership already ended on or before requested end date");
        }
        if (closedAt == null) {
            throw new IllegalArgumentException("closedAt is required");
        }
        this.validTo = endDate;
        this.closedByAccountId = actorAccountId;
        this.closedAt = closedAt;
    }

    public boolean isEffectiveOn(LocalDate date) {
        return !date.isBefore(this.validFrom)
                && (this.validTo == null || date.isBefore(this.validTo));
    }

    public boolean coversPeriod(LocalDate from, LocalDate to) {
        if (from.isBefore(this.validFrom)) {
            return false;
        }
        if (this.validTo == null) {
            return true;
        }
        return to != null && !to.isAfter(this.validTo);
    }

    public Long getId() { return id; }
    public Long getUnitId() { return unitId; }
    public Long getOwnerPersonId() { return ownerPersonId; }
    public BigDecimal getSharePercentage() { return sharePercentage; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getClosedByAccountId() { return closedByAccountId; }
    public Instant getClosedAt() { return closedAt; }
}

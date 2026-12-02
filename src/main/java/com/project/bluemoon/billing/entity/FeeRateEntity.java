package com.project.bluemoon.billing.entity;

import com.project.bluemoon.property.api.UnitType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "fee_rate")
public class FeeRateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fee_rate_id")
    private Long id;

    @Column(name = "fee_type_id", nullable = false, updatable = false)
    private Long feeTypeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false, length = 20, updatable = false)
    private UnitType unitType;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4, updatable = false)
    private BigDecimal unitPrice;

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

    @Column(name = "active_unit_type", insertable = false, updatable = false)
    private String activeUnitType;

    protected FeeRateEntity() {}

    public FeeRateEntity(
            Long feeTypeId,
            UnitType unitType,
            BigDecimal unitPrice,
            LocalDate validFrom,
            LocalDate validTo,
            Long recordedByAccountId,
            Instant recordedAt) {
        if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("unitPrice must be strictly positive");
        }
        if (validFrom == null || (validTo != null && !validTo.isAfter(validFrom))) {
            throw new IllegalArgumentException("Invalid fee rate validity range");
        }
        this.feeTypeId = feeTypeId;
        this.unitType = unitType;
        this.unitPrice = unitPrice;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
    }

    public void closeAt(LocalDate endDate, long actorAccountId, Instant closedAt) {
        if (endDate == null || !endDate.isAfter(this.validFrom)) {
            throw new IllegalArgumentException("validTo must be strictly after validFrom");
        }
        if (this.validTo != null && !endDate.isBefore(this.validTo)) {
            throw new IllegalStateException("Fee rate already closed on or before requested date");
        }
        if (closedAt == null) {
            throw new IllegalArgumentException("closedAt is required");
        }
        this.validTo = endDate;
        this.closedByAccountId = actorAccountId;
        this.closedAt = closedAt;
    }

    public Long getId() { return id; }
    public Long getFeeTypeId() { return feeTypeId; }
    public UnitType getUnitType() { return unitType; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getClosedByAccountId() { return closedByAccountId; }
    public Instant getClosedAt() { return closedAt; }
    public String getActiveUnitType() { return activeUnitType; }
}
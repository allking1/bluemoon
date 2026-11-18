package com.project.bluemoon.property.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "billing_responsibility")
public class BillingResponsibilityEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "responsibility_id")
    private Long id;

    @Column(name = "unit_id", nullable = false, updatable = false)
    private Long unitId;

    @Column(name = "responsible_person_id", nullable = false, updatable = false)
    private Long responsiblePersonId;

    @Enumerated(EnumType.STRING)
    @Column(name = "responsibility_type", nullable = false, length = 24, updatable = false)
    private ResponsibilityType responsibilityType;

    @Column(name = "ownership_id", updatable = false)
    private Long ownershipId;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "evidence_ref", length = 255, updatable = false)
    private String evidenceRef;

    @Column(name = "recorded_by_account_id", nullable = false, updatable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "closed_by_account_id")
    private Long closedByAccountId;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected BillingResponsibilityEntity() {}

    public BillingResponsibilityEntity(
            Long unitId,
            Long responsiblePersonId,
            ResponsibilityType responsibilityType,
            Long ownershipId,
            LocalDate validFrom,
            LocalDate validTo,
            String evidenceRef,
            Long recordedByAccountId,
            Instant recordedAt) {
        if (validTo != null && !validTo.isAfter(validFrom)) {
            throw new IllegalArgumentException("validTo must be after validFrom");
        }
        this.unitId = unitId;
        this.responsiblePersonId = responsiblePersonId;
        this.responsibilityType = responsibilityType;
        this.ownershipId = ownershipId;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.evidenceRef = evidenceRef;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
    }

    public void closeAt(LocalDate endDate, long actorAccountId, Instant closedAt) {
        if (endDate == null || !endDate.isAfter(this.validFrom)) {
            throw new IllegalArgumentException("End date must be strictly after validFrom");
        }
        if (this.validTo != null && endDate.isAfter(this.validTo)) {
            throw new IllegalStateException("Responsibility already ended earlier");
        }
        this.validTo = endDate;
        this.closedByAccountId = actorAccountId;
        this.closedAt = closedAt;
    }

    public Long getId() { return id; }
    public Long getUnitId() { return unitId; }
    public Long getResponsiblePersonId() { return responsiblePersonId; }
    public ResponsibilityType getResponsibilityType() { return responsibilityType; }
    public Long getOwnershipId() { return ownershipId; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public String getEvidenceRef() { return evidenceRef; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getClosedByAccountId() { return closedByAccountId; }
    public Instant getClosedAt() { return closedAt; }
}

package com.project.bluemoon.residency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "parking_card")
public class ParkingCard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "card_id")
    private Long id;

    @Column(name = "household_id")
    private Long householdId;

    @Column(name = "requested_by_person_id")
    private Long requestedByPersonId;

    @Column(name = "requested_by_account_id")
    private Long requestedByAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type")
    private ParkingVehicleType vehicleType;

    @Column(name = "license_plate")
    private String licensePlate;

    @Column(name = "vehicle_description")
    private String vehicleDescription;

    @Column(name = "card_number")
    private String cardNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ParkingCardStatus status;

    @Column(name = "suspended", nullable = false)
    private boolean suspended;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "reviewed_by_account_id")
    private Long reviewedByAccountId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_reason")
    private String reviewReason;

    @Column(name = "revoked_by_account_id")
    private Long revokedByAccountId;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason")
    private String revokeReason;

    @Version
    private Long version;

    protected ParkingCard() {}

    public ParkingCard(long householdId, Long personId, long actorId, ParkingVehicleType vehicleType,
                       String licensePlate, String vehicleDescription, Instant requestedAt) {
        this.householdId = householdId;
        this.requestedByPersonId = personId;
        this.requestedByAccountId = actorId;
        this.vehicleType = vehicleType;
        this.licensePlate = licensePlate;
        this.vehicleDescription = vehicleDescription;
        this.requestedAt = requestedAt;
        this.status = ParkingCardStatus.PENDING;
    }

    public void approve(String number, LocalDate from, String reason, long actorId, Instant now) {
        this.cardNumber = number;
        this.validFrom = from;
        this.status = ParkingCardStatus.ACTIVE;
        review(reason, actorId, now);
    }

    public void reject(String reason, long actorId, Instant now) {
        this.status = ParkingCardStatus.REJECTED;
        review(reason, actorId, now);
    }

    private void review(String reason, long actorId, Instant now) {
        this.reviewReason = reason;
        this.reviewedByAccountId = actorId;
        this.reviewedAt = now;
    }

    public void cancel() {
        this.status = ParkingCardStatus.CANCELLED;
    }

    public void setSuspended(boolean suspended) {
        this.suspended = suspended;
    }

    public void revoke(LocalDate to, String reason, long actorId, Instant now) {
        this.suspended = false;
        this.status = ParkingCardStatus.REVOKED;
        this.validTo = to;
        this.revokeReason = reason;
        this.revokedByAccountId = actorId;
        this.revokedAt = now;
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public Long getRequestedByPersonId() { return requestedByPersonId; }
    public Long getRequestedByAccountId() { return requestedByAccountId; }
    public ParkingVehicleType getVehicleType() { return vehicleType; }
    public String getLicensePlate() { return licensePlate; }
    public String getVehicleDescription() { return vehicleDescription; }
    public String getCardNumber() { return cardNumber; }
    public ParkingCardStatus getStatus() { return status; }
    public boolean isSuspended() { return suspended; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public Instant getRequestedAt() { return requestedAt; }
    public Long getReviewedByAccountId() { return reviewedByAccountId; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewReason() { return reviewReason; }
    public Long getRevokedByAccountId() { return revokedByAccountId; }
    public Instant getRevokedAt() { return revokedAt; }
    public String getRevokeReason() { return revokeReason; }
    public Long getVersion() { return version; }
}

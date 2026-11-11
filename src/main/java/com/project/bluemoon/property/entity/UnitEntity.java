package com.project.bluemoon.property.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "unit")
public class UnitEntity {
    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "unit_id")
    private Long id;

    @Column(name = "unit_code", nullable = false, length = 40)
    private String unitCode;

    @Column(name = "floor_number", nullable = false)
    private Short floorNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false, length = 20)
    private UnitType unitType;
    
    @Column(name = "billable_area_m2", precision = 12, scale = 2)
    private BigDecimal billableAreaM2;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private UnitStatus status;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "created_by_account_id", nullable = false, updatable = false)
    private Long createdByAccountId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected UnitEntity() {}

    public UnitEntity(String unitCode, Short floorNumber, UnitType unitType, BigDecimal billableAreaM2, long actorAccountId, Instant now){
        this.unitCode = unitCode;
        this.floorNumber = floorNumber;
        this.unitType = unitType;
        this.billableAreaM2 = billableAreaM2;
        this.status = UnitStatus.DRAFT;
        this.createdByAccountId = actorAccountId;
        this.createdAt = now;
    }

    public void replaceDraft(String code, Short floor, UnitType type, BigDecimal area) {
        if (status != UnitStatus.DRAFT) {
            throw new IllegalStateException("Only draft units can be changed");
        }
        this.unitCode = code;
        this.floorNumber = floor;
        this.unitType = type;
        this.billableAreaM2 = area;
      }

    public void activate(Instant now) {
        if (status != UnitStatus.DRAFT || billableAreaM2 == null) {
            throw new IllegalStateException("Draft unit with area required");
        }
        this.status = UnitStatus.ACTIVE;
        this.activatedAt = now;
    }

    public void updateActiveLocation(String normalizedCode, Short floorNumber) {
        if (status != UnitStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Only an active unit has active-location updates");
        }
        this.unitCode = normalizedCode;
        this.floorNumber = floorNumber;
    }
    
    public Long getId() { return id; }
    public String getUnitCode() { return unitCode; }
    public Short getFloorNumber() { return floorNumber; }
    public UnitType getUnitType() { return unitType; }
    public BigDecimal getBillableAreaM2() { return billableAreaM2; }
    public UnitStatus getStatus() { return status; }
    public Instant getActivatedAt() { return activatedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getVersion() { return version; }
    public Long getCreatedByAccountId() {return createdByAccountId;}
}

package com.project.bluemoon.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "fee_type")
public class FeeTypeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fee_type_id")
    private Long id;

    @Column(name = "fee_code", nullable = false, length = 40, updatable = false)
    private String feeCode;

    @Column(name = "fee_name", nullable = false, length = 150)
    private String feeName;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_method", nullable = false, length = 24)
    private CalculationMethod calculationMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "quantity_source", nullable = false, length = 32)
    private QuantitySource quantitySource = QuantitySource.MANUAL;

    @Column(name = "unit_of_measure", nullable = false, length = 24)
    private String unitOfMeasure;

    @Convert(converter = TinyIntBooleanConverter.class)
    @Column(name = "is_mandatory", nullable = false)
    private Boolean mandatory;

    @Convert(converter = TinyIntBooleanConverter.class)
    @Column(name = "is_active", nullable = false)
    private Boolean active;

    @Column(name = "created_by_account_id", nullable = false, updatable = false)
    private Long createdByAccountId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected FeeTypeEntity() {}

    public FeeTypeEntity(
            String feeCode,
            String feeName,
            CalculationMethod calculationMethod,
            String unitOfMeasure,
            boolean mandatory,
            boolean active,
            Long createdByAccountId,
            Instant createdAt) {
        this.feeCode = feeCode;
        this.feeName = feeName;
        this.calculationMethod = calculationMethod;
        this.unitOfMeasure = unitOfMeasure;
        this.mandatory = mandatory;
        this.active = active;
        this.createdByAccountId = createdByAccountId;
        this.createdAt = createdAt;
    }

    public void updateDetails(
            String feeName,
            CalculationMethod calculationMethod,
            String unitOfMeasure,
            boolean mandatory,
            boolean active) {
        this.feeName = feeName;
        this.calculationMethod = calculationMethod;
        this.unitOfMeasure = unitOfMeasure;
        this.mandatory = mandatory;
        this.active = active;
    }

    public QuantitySource getQuantitySource() { return quantitySource; }

    public void changeQuantitySource(QuantitySource quantitySource) {
        this.quantitySource = quantitySource;
    }

    public Long getId() { return id; }
    public String getFeeCode() { return feeCode; }
    public String getFeeName() { return feeName; }
    public CalculationMethod getCalculationMethod() { return calculationMethod; }
    public String getUnitOfMeasure() { return unitOfMeasure; }
    public boolean isMandatory() { return Boolean.TRUE.equals(mandatory); }
    public boolean isActive() { return Boolean.TRUE.equals(active); }
    public Long getCreatedByAccountId() { return createdByAccountId; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getVersion() { return version; }
}
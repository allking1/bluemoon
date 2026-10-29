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

@Entity
@Table(name = "household")
public class Household {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "household_id")
    private Long id;

    @Column(name = "household_code", nullable = false, length = 40)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private HouseholdStatus status;

    @Column(name = "created_by_account_id", nullable = false)
    private Long createdByAccountId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Household() {
    }

    private Household(String code, Long createdByAccountId, Instant createdAt) {
        this.code = code;
        this.status = HouseholdStatus.ACTIVE;
        this.createdByAccountId = createdByAccountId;
        this.version = 0L;
        this.createdAt = createdAt;
    }

    public static Household create(String code, Long createdByAccountId, Instant createdAt) {
        return new Household(code, createdByAccountId, createdAt);
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public HouseholdStatus getStatus() {
        return status;
    }

    public Long getCreatedByAccountId() {
        return createdByAccountId;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

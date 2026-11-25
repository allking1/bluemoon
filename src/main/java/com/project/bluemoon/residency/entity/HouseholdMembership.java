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
@Table(name = "household_membership")
public class HouseholdMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "membership_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Enumerated(EnumType.STRING)
    @Column(name = "member_role", nullable = false, length = 16)
    private MemberRole role;

    @Column(name = "relationship_to_head", length = 100)
    private String relationshipToHead;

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

    protected HouseholdMembership() {
    }

    private HouseholdMembership(
            Household household,
            Long personId,
            MemberRole role,
            String relationshipToHead,
            LocalDate validFrom,
            Long recordedByAccountId,
            Instant recordedAt) {
        this.household = household;
        this.personId = personId;
        this.role = role;
        this.relationshipToHead = relationshipToHead;
        this.validFrom = validFrom;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
    }

    public static HouseholdMembership createHead(
            Household household,
            Long personId,
            LocalDate validFrom,
            Long recordedByAccountId,
            Instant recordedAt) {
        return new HouseholdMembership(
                household,
                personId,
                MemberRole.HEAD,
                null,
                validFrom,
                recordedByAccountId,
                recordedAt);
    }

    public static HouseholdMembership createMember(
            Household household,
            Long personId,
            LocalDate validFrom,
            Long recordedByAccountId,
            Instant recordedAt) {
        return createMember(household, personId, null, validFrom, recordedByAccountId, recordedAt);
    }

    public static HouseholdMembership createMember(
            Household household,
            Long personId,
            String relationshipToHead,
            LocalDate validFrom,
            Long recordedByAccountId,
            Instant recordedAt) {
        return new HouseholdMembership(
                household,
                personId,
                MemberRole.MEMBER,
                relationshipToHead,
                validFrom,
                recordedByAccountId,
                recordedAt);
    }

    public void end(LocalDate validTo, Long actorAccountId, Instant at) {
        this.validTo = validTo;
        this.endedByAccountId = actorAccountId;
        this.endedAt = at;
    }

    public void reopen() {
        this.validTo = null;
        this.endedByAccountId = null;
        this.endedAt = null;
    }

    public void setOriginChangeId(Long originChangeId) {
        this.originChangeId = originChangeId;
    }

    public Long getId() {
        return id;
    }

    public Household getHousehold() {
        return household;
    }

    public Long getPersonId() {
        return personId;
    }

    public MemberRole getRole() {
        return role;
    }

    public String getRelationshipToHead() {
        return relationshipToHead;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public Long getRecordedByAccountId() {
        return recordedByAccountId;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public Long getEndedByAccountId() {
        return endedByAccountId;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public Long getOriginChangeId() {
        return originChangeId;
    }
}

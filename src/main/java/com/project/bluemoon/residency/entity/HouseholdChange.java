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
@Table(name = "household_change")
public class HouseholdChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "change_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 20)
    private HouseholdChangeType type;

    @Column(name = "effective_on", nullable = false)
    private LocalDate effectiveOn;

    @Column(name = "source_membership_id", nullable = false)
    private Long sourceMembershipId;

    @Column(name = "target_membership_id")
    private Long targetMembershipId;

    @Column(name = "source_person_id", nullable = false)
    private Long sourcePersonId;

    @Column(name = "target_person_id")
    private Long targetPersonId;

    @Column(name = "recorded_by_account_id", nullable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "cancelled_by_account_id")
    private Long cancelledByAccountId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected HouseholdChange() {
    }

    private HouseholdChange(Household household, HouseholdChangeType type, LocalDate effectiveOn,
                            Long sourceMembershipId, Long targetMembershipId,
                            Long sourcePersonId, Long targetPersonId,
                            Long recordedByAccountId, Instant recordedAt) {
        this.household = household;
        this.type = type;
        this.effectiveOn = effectiveOn;
        this.sourceMembershipId = sourceMembershipId;
        this.targetMembershipId = targetMembershipId;
        this.sourcePersonId = sourcePersonId;
        this.targetPersonId = targetPersonId;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
    }

    public static HouseholdChange leave(Household household, HouseholdMembership member,
                                        LocalDate on, Long actorAccountId, Instant at) {
        return new HouseholdChange(household, HouseholdChangeType.LEAVE, on,
                member.getId(), null, member.getPersonId(), null, actorAccountId, at);
    }

    public static HouseholdChange transfer(Household household, HouseholdMembership oldHead,
                                           HouseholdMembership newHead, LocalDate on,
                                           Long actorAccountId, Instant at) {
        return new HouseholdChange(household, HouseholdChangeType.HEAD_TRANSFER, on,
                oldHead.getId(), newHead.getId(), oldHead.getPersonId(),
                newHead.getPersonId(), actorAccountId, at);
    }

    public void cancel(Long actorAccountId, Instant at) {
        this.cancelledByAccountId = actorAccountId;
        this.cancelledAt = at;
    }

    public Long getId() { return id; }
    public Household getHousehold() { return household; }
    public HouseholdChangeType getType() { return type; }
    public LocalDate getEffectiveOn() { return effectiveOn; }
    public Long getSourceMembershipId() { return sourceMembershipId; }
    public Long getTargetMembershipId() { return targetMembershipId; }
    public Long getSourcePersonId() { return sourcePersonId; }
    public Long getTargetPersonId() { return targetPersonId; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public Long getCancelledByAccountId() { return cancelledByAccountId; }
    public Instant getCancelledAt() { return cancelledAt; }
}

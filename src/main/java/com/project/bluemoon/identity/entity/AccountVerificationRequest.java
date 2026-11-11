package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
    name = "account_verification_request",
    indexes = {
        @Index(name = "ix_verification_queue", columnList = "status, submitted_at, request_id"),
        @Index(name = "ix_verification_account", columnList = "account_id, submitted_at")
    }
)
public class AccountVerificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @Column(name = "claimed_full_name", nullable = false, length = 200)
    private String claimedFullName;

    @Column(name = "claimed_unit_code", length = 40)
    private String claimedUnitCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private VerificationStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matched_person_id")
    private Person matchedPerson;

    @Column(name = "evidence_ref", length = 255)
    private String evidenceRef;

    @Column(name = "review_reason", length = 255)
    private String reviewReason;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_account_id")
    private UserAccount reviewedBy;

    @Column(name = "pending_account_id", insertable = false, updatable = false)
    private Long pendingAccountId;

    public AccountVerificationRequest() {}

    public AccountVerificationRequest(UserAccount account, String claimedFullName, String claimedUnitCode) {
        this.account = account;
        this.claimedFullName = claimedFullName;
        this.claimedUnitCode = claimedUnitCode;
        this.status = VerificationStatus.PENDING;
    }

    @PrePersist
    protected void onCreate() {
        if (this.submittedAt == null) this.submittedAt = Instant.now();
        if (this.status == null) this.status = VerificationStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UserAccount getAccount() {
        return account;
    }

    public void setAccount(UserAccount account) {
        this.account = account;
    }

    public String getClaimedFullName() {
        return claimedFullName;
    }

    public void setClaimedFullName(String claimedFullName) {
        this.claimedFullName = claimedFullName;
    }

    public String getClaimedUnitCode() {
        return claimedUnitCode;
    }

    public void setClaimedUnitCode(String claimedUnitCode) {
        this.claimedUnitCode = claimedUnitCode;
    }

    public VerificationStatus getStatus() {
        return status;
    }

    public void setStatus(VerificationStatus status) {
        this.status = status;
    }

    public Person getMatchedPerson() {
        return matchedPerson;
    }

    public void setMatchedPerson(Person matchedPerson) {
        this.matchedPerson = matchedPerson;
    }

    public String getEvidenceRef() {
        return evidenceRef;
    }

    public void setEvidenceRef(String evidenceRef) {
        this.evidenceRef = evidenceRef;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public void setReviewReason(String reviewReason) {
        this.reviewReason = reviewReason;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public UserAccount getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(UserAccount reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public Long getPendingAccountId() {
        return pendingAccountId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AccountVerificationRequest that = (AccountVerificationRequest) o;
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
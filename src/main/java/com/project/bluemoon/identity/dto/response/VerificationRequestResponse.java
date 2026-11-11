package com.project.bluemoon.identity.dto.response;

import com.project.bluemoon.identity.entity.VerificationStatus;

import java.time.Instant;

public class VerificationRequestResponse {

    private Long requestId;
    private Long accountId;
    private String username;
    private String claimedFullName;
    private String claimedUnitCode;
    private VerificationStatus status;
    private PersonSummaryResponse matchedPerson;
    private String evidenceRef;
    private String reviewReason;
    private Instant submittedAt;
    private Instant reviewedAt;
    private Long reviewedByAccountId;

    public VerificationRequestResponse() {}

    public VerificationRequestResponse(Long requestId, Long accountId, String username,
                                       String claimedFullName, String claimedUnitCode,
                                       VerificationStatus status, PersonSummaryResponse matchedPerson,
                                       String evidenceRef, String reviewReason,
                                       Instant submittedAt, Instant reviewedAt, Long reviewedByAccountId) {
        this.requestId = requestId;
        this.accountId = accountId;
        this.username = username;
        this.claimedFullName = claimedFullName;
        this.claimedUnitCode = claimedUnitCode;
        this.status = status;
        this.matchedPerson = matchedPerson;
        this.evidenceRef = evidenceRef;
        this.reviewReason = reviewReason;
        this.submittedAt = submittedAt;
        this.reviewedAt = reviewedAt;
        this.reviewedByAccountId = reviewedByAccountId;
    }

    public Long getRequestId() {
        return requestId;
    }

    public void setRequestId(Long requestId) {
        this.requestId = requestId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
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

    public PersonSummaryResponse getMatchedPerson() {
        return matchedPerson;
    }

    public void setMatchedPerson(PersonSummaryResponse matchedPerson) {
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

    public Long getReviewedByAccountId() {
        return reviewedByAccountId;
    }

    public void setReviewedByAccountId(Long reviewedByAccountId) {
        this.reviewedByAccountId = reviewedByAccountId;
    }
}

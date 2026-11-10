package com.project.bluemoon.identity.dto.request;

import jakarta.validation.constraints.Size;

public class VerificationReviewRequest {

    private Long matchedPersonId;

    @Size(max = 255, message = "Tham chiếu bằng chứng tối đa 255 ký tự")
    private String evidenceRef;

    @Size(max = 255, message = "Lý do xét duyệt tối đa 255 ký tự")
    private String reviewReason;

    public VerificationReviewRequest() {}

    public VerificationReviewRequest(Long matchedPersonId, String evidenceRef, String reviewReason) {
        this.matchedPersonId = matchedPersonId;
        this.evidenceRef = evidenceRef;
        this.reviewReason = reviewReason;
    }

    public Long getMatchedPersonId() {
        return matchedPersonId;
    }

    public void setMatchedPersonId(Long matchedPersonId) {
        this.matchedPersonId = matchedPersonId;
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
}

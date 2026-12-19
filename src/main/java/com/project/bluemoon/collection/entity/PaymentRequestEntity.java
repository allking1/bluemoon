package com.project.bluemoon.collection.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "payment_request")
public class PaymentRequestEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id")
    private Long id;

    @Column(name = "reference_code", nullable = false, length = 32, updatable = false)
    private String referenceCode;

    @Column(name = "requester_account_id", nullable = false, updatable = false)
    private Long requesterAccountId;

    @Column(name = "payer_person_id", nullable = false, updatable = false)
    private Long payerPersonId;

    @Column(name = "payer_name_snapshot", nullable = false, length = 200, updatable = false)
    private String payerNameSnapshot;

    @Column(name = "total_amount", nullable = false, precision = 18, scale = 0, updatable = false)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PaymentRequestStatus status;

    @Column(name = "qr_payload", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String qrPayload;

    @Column(name = "bank_bin", nullable = false, length = 16, updatable = false)
    private String bankBin;

    @Column(name = "bank_name", nullable = false, length = 120, updatable = false)
    private String bankName;

    @Column(name = "bank_account_no", nullable = false, length = 64, updatable = false)
    private String bankAccountNo;

    @Column(name = "bank_account_name", nullable = false, length = 120, updatable = false)
    private String bankAccountName;

    @Column(name = "transfer_content", nullable = false, length = 99, updatable = false)
    private String transferContent;

    @Column(name = "accountant_message", length = 255, updatable = false)
    private String accountantMessage;

    @Column(name = "resident_bank_ref", length = 100)
    private String residentBankRef;

    @Column(name = "resident_note", length = 255)
    private String residentNote;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_by_account_id")
    private Long reviewedByAccountId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_reason", length = 255)
    private String reviewReason;

    @Column(name = "approved_payment_id")
    private Long approvedPaymentId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<PaymentRequestItemEntity> items = new ArrayList<>();

    protected PaymentRequestEntity() {}

    public PaymentRequestEntity(
            String referenceCode,
            Long requesterAccountId,
            Long payerPersonId,
            String payerNameSnapshot,
            BigDecimal totalAmount,
            String qrPayload,
            String bankBin,
            String bankName,
            String bankAccountNo,
            String bankAccountName,
            String transferContent,
            String accountantMessage,
            Instant expiresAt,
            Instant createdAt) {
        this.referenceCode = referenceCode;
        this.requesterAccountId = requesterAccountId;
        this.payerPersonId = payerPersonId;
        this.payerNameSnapshot = payerNameSnapshot;
        this.totalAmount = totalAmount;
        this.status = PaymentRequestStatus.PENDING;
        this.qrPayload = qrPayload;
        this.bankBin = bankBin;
        this.bankName = bankName;
        this.bankAccountNo = bankAccountNo;
        this.bankAccountName = bankAccountName;
        this.transferContent = transferContent;
        this.accountantMessage = accountantMessage;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public void addItem(PaymentRequestItemEntity item) {
        item.attachTo(this);
        this.items.add(item);
    }

    public void submit(String bankRef, String note, Instant submittedAt) {
        this.status = PaymentRequestStatus.SUBMITTED;
        if (bankRef != null && !bankRef.isBlank()) {
            this.residentBankRef = bankRef.trim();
        }
        if (note != null && !note.isBlank()) {
            this.residentNote = note.trim();
        }
        this.submittedAt = submittedAt;
    }

    public void cancel() {
        this.status = PaymentRequestStatus.CANCELLED;
    }

    public void expire() {
        this.status = PaymentRequestStatus.EXPIRED;
    }

    public void approve(Long reviewerAccountId, Long paymentId, String note, Instant reviewedAt) {
        this.status = PaymentRequestStatus.APPROVED;
        this.reviewedByAccountId = reviewerAccountId;
        this.approvedPaymentId = paymentId;
        this.reviewReason = (note != null && !note.isBlank()) ? note.trim() : null;
        this.reviewedAt = reviewedAt;
    }

    public void reject(Long reviewerAccountId, String reason, Instant reviewedAt) {
        this.status = PaymentRequestStatus.REJECTED;
        this.reviewedByAccountId = reviewerAccountId;
        this.reviewReason = reason.trim();
        this.reviewedAt = reviewedAt;
    }

    public boolean isExpiredAt(Instant now) {
        return (status == PaymentRequestStatus.PENDING || status == PaymentRequestStatus.SUBMITTED)
                && !expiresAt.isAfter(now);
    }

    public Long getId() {
        return id;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public Long getRequesterAccountId() {
        return requesterAccountId;
    }

    public Long getPayerPersonId() {
        return payerPersonId;
    }

    public String getPayerNameSnapshot() {
        return payerNameSnapshot;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public PaymentRequestStatus getStatus() {
        return status;
    }

    public String getQrPayload() {
        return qrPayload;
    }

    public String getBankBin() {
        return bankBin;
    }

    public String getBankName() {
        return bankName;
    }

    public String getBankAccountNo() {
        return bankAccountNo;
    }

    public String getBankAccountName() {
        return bankAccountName;
    }

    public String getTransferContent() {
        return transferContent;
    }

    public String getAccountantMessage() {
        return accountantMessage;
    }

    public String getResidentBankRef() {
        return residentBankRef;
    }

    public String getResidentNote() {
        return residentNote;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Long getReviewedByAccountId() {
        return reviewedByAccountId;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public Long getApprovedPaymentId() {
        return approvedPaymentId;
    }

    public Long getVersion() {
        return version;
    }

    public List<PaymentRequestItemEntity> getItems() {
        return Collections.unmodifiableList(items);
    }
}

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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "payment")
public class PaymentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "payment_id")
    private Long id;

    @Column(name = "payment_number", nullable = false, length = 64, updatable = false)
    private String paymentNumber;

    @Column(name = "payer_person_id", updatable = false)
    private Long payerPersonId;

    @Column(name = "payer_name_snapshot", nullable = false, length = 200, updatable = false)
    private String payerNameSnapshot;

    @Column(name = "total_amount", nullable = false, precision = 18, scale = 0, updatable = false)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20, updatable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "bank_reference", length = 100, updatable = false)
    private String bankReference;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "recorded_by_account_id", nullable = false, updatable = false)
    private Long recordedByAccountId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PaymentStatus status;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, columnDefinition = "BINARY(32)", updatable = false)
    private byte[] requestHash;

    @Column(name = "voided_by_account_id")
    private Long voidedByAccountId;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "void_reason", length = 255)
    private String voidReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @OneToMany(mappedBy = "payment", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    private List<ReceiptEntity> receipts = new ArrayList<>();

    protected PaymentEntity() {}

    public PaymentEntity(
            String paymentNumber,
            Long payerPersonId,
            String payerNameSnapshot,
            BigDecimal totalAmount,
            PaymentMethod paymentMethod,
            String bankReference,
            Instant receivedAt,
            Long recordedByAccountId,
            Instant recordedAt,
            String idempotencyKey,
            byte[] requestHash) {
        if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("totalAmount must be strictly positive");
        }
        if (requestHash == null || requestHash.length != 32) {
            throw new IllegalArgumentException("requestHash must be 32-byte SHA-256");
        }
        this.paymentNumber = paymentNumber;
        this.payerPersonId = payerPersonId;
        this.payerNameSnapshot = payerNameSnapshot;
        this.totalAmount = totalAmount;
        this.paymentMethod = paymentMethod;
        this.bankReference = bankReference;
        this.receivedAt = receivedAt;
        this.recordedByAccountId = recordedByAccountId;
        this.recordedAt = recordedAt;
        this.status = PaymentStatus.POSTED;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = Arrays.copyOf(requestHash, requestHash.length);
    }

    public void addReceipt(ReceiptEntity receipt) {
        receipt.attachTo(this);
        this.receipts.add(receipt);
    }

    public void voidPayment(long actorAccountId, Instant voidedAt, String reason) {
        if (this.status == PaymentStatus.VOIDED) {
            throw new IllegalStateException("Payment is already voided");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("voidReason is required");
        }
        if (voidedAt == null) {
            throw new IllegalArgumentException("voidedAt is required");
        }
        this.status = PaymentStatus.VOIDED;
        this.voidedByAccountId = actorAccountId;
        this.voidedAt = voidedAt;
        this.voidReason = reason.trim();
    }

    public Long getId() { return id; }
    public String getPaymentNumber() { return paymentNumber; }
    public Long getPayerPersonId() { return payerPersonId; }
    public String getPayerNameSnapshot() { return payerNameSnapshot; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getBankReference() { return bankReference; }
    public Instant getReceivedAt() { return receivedAt; }
    public Long getRecordedByAccountId() { return recordedByAccountId; }
    public Instant getRecordedAt() { return recordedAt; }
    public PaymentStatus getStatus() { return status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public byte[] getRequestHash() {
        return requestHash != null ? Arrays.copyOf(requestHash, requestHash.length) : null;
    }
    public Long getVoidedByAccountId() { return voidedByAccountId; }
    public Instant getVoidedAt() { return voidedAt; }
    public String getVoidReason() { return voidReason; }
    public Long getVersion() { return version; }
    public List<ReceiptEntity> getReceipts() { return Collections.unmodifiableList(receipts); }
}
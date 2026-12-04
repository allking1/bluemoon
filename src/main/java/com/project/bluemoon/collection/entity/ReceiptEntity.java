package com.project.bluemoon.collection.entity;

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
import java.math.BigDecimal;

@Entity
@Table(name = "receipt")
public class ReceiptEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "receipt_id")
    private Long id;

    @Column(name = "receipt_number", nullable = false, length = 64, updatable = false)
    private String receiptNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, updatable = false)
    private PaymentEntity payment;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose_type", nullable = false, length = 16, updatable = false)
    private ReceiptPurposeType purposeType;

    @Column(name = "invoice_line_id", updatable = false)
    private Long invoiceLineId;

    @Column(name = "campaign_id", updatable = false)
    private Long campaignId;

    @Column(name = "household_id", updatable = false)
    private Long householdId;

    @Column(name = "amount", nullable = false, precision = 18, scale = 0, updatable = false)
    private BigDecimal amount;

    protected ReceiptEntity() {}

    private ReceiptEntity(
            String receiptNumber,
            ReceiptPurposeType purposeType,
            Long invoiceLineId,
            Long campaignId,
            Long householdId,
            BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("receipt amount must be strictly positive");
        }
        this.receiptNumber = receiptNumber;
        this.purposeType = purposeType;
        this.invoiceLineId = invoiceLineId;
        this.campaignId = campaignId;
        this.householdId = householdId;
        this.amount = amount;
    }

    public static ReceiptEntity forFee(
            String receiptNumber, Long invoiceLineId, BigDecimal amount) {
        if (invoiceLineId == null || invoiceLineId <= 0) {
            throw new IllegalArgumentException("invoiceLineId must be positive for FEE receipt");
        }
        return new ReceiptEntity(
                receiptNumber, ReceiptPurposeType.FEE, invoiceLineId, null, null, amount);
    }

    public static ReceiptEntity forContribution(
            String receiptNumber, Long campaignId, Long householdId, BigDecimal amount) {
        if (campaignId == null || campaignId <= 0 || householdId == null || householdId <= 0) {
            throw new IllegalArgumentException(
                    "campaignId and householdId must be positive for CONTRIBUTION receipt");
        }
        return new ReceiptEntity(
                receiptNumber, ReceiptPurposeType.CONTRIBUTION, null, campaignId, householdId, amount);
    }

    void attachTo(PaymentEntity payment) {
        this.payment = payment;
    }

    public Long getId() { return id; }
    public String getReceiptNumber() { return receiptNumber; }
    public PaymentEntity getPayment() { return payment; }
    public ReceiptPurposeType getPurposeType() { return purposeType; }
    public Long getInvoiceLineId() { return invoiceLineId; }
    public Long getCampaignId() { return campaignId; }
    public Long getHouseholdId() { return householdId; }
    public BigDecimal getAmount() { return amount; }
}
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
@Table(name = "payment_request_item")
public class PaymentRequestItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "item_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false, updatable = false)
    private PaymentRequestEntity request;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose_type", nullable = false, length = 16, updatable = false)
    private ReceiptPurposeType purposeType;

    @Column(name = "invoice_id", updatable = false)
    private Long invoiceId;

    @Column(name = "invoice_line_id", updatable = false)
    private Long invoiceLineId;

    @Column(name = "campaign_id", updatable = false)
    private Long campaignId;

    @Column(name = "household_id", updatable = false)
    private Long householdId;

    @Column(name = "amount", nullable = false, precision = 18, scale = 0, updatable = false)
    private BigDecimal amount;

    @Column(name = "description_snapshot", nullable = false, length = 255, updatable = false)
    private String descriptionSnapshot;

    protected PaymentRequestItemEntity() {}

    public static PaymentRequestItemEntity forFee(
            Long invoiceId, Long invoiceLineId, BigDecimal amount, String descriptionSnapshot) {
        PaymentRequestItemEntity item = new PaymentRequestItemEntity();
        item.purposeType = ReceiptPurposeType.FEE;
        item.invoiceId = invoiceId;
        item.invoiceLineId = invoiceLineId;
        item.amount = amount;
        item.descriptionSnapshot = truncate(descriptionSnapshot, 255);
        return item;
    }

    public static PaymentRequestItemEntity forContribution(
            Long campaignId, Long householdId, BigDecimal amount, String descriptionSnapshot) {
        PaymentRequestItemEntity item = new PaymentRequestItemEntity();
        item.purposeType = ReceiptPurposeType.CONTRIBUTION;
        item.campaignId = campaignId;
        item.householdId = householdId;
        item.amount = amount;
        item.descriptionSnapshot = truncate(descriptionSnapshot, 255);
        return item;
    }

    void attachTo(PaymentRequestEntity request) {
        this.request = request;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    public Long getId() {
        return id;
    }

    public PaymentRequestEntity getRequest() {
        return request;
    }

    public ReceiptPurposeType getPurposeType() {
        return purposeType;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public Long getInvoiceLineId() {
        return invoiceLineId;
    }

    public Long getCampaignId() {
        return campaignId;
    }

    public Long getHouseholdId() {
        return householdId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getDescriptionSnapshot() {
        return descriptionSnapshot;
    }
}

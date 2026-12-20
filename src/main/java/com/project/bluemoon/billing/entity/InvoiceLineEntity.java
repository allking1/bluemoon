package com.project.bluemoon.billing.entity;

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
import java.math.RoundingMode;

@Entity
@Table(name = "invoice_line")
public class InvoiceLineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invoice_line_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private InvoiceEntity invoice;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @Column(name = "fee_type_id", nullable = false)
    private Long feeTypeId;

    @Column(name = "fee_rate_id")
    private Long feeRateId;

    @Column(name = "description_snapshot", nullable = false, length = 255)
    private String descriptionSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_method_snapshot", nullable = false, length = 24)
    private CalculationMethod calculationMethodSnapshot;

    @Column(name = "unit_of_measure_snapshot", nullable = false, length = 24)
    private String unitOfMeasureSnapshot;

    @Column(name = "quantity", nullable = false, precision = 14, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal amount;

    @Column(name = "paid_amount", nullable = false, precision = 18, scale = 0)
    private BigDecimal paidAmount;

    protected InvoiceLineEntity() {}

    public InvoiceLineEntity(
            int lineNumber,
            Long feeTypeId,
            Long feeRateId,
            String descriptionSnapshot,
            CalculationMethod calculationMethodSnapshot,
            String unitOfMeasureSnapshot,
            BigDecimal quantity,
            BigDecimal unitPrice) {
        if (lineNumber <= 0) {
            throw new IllegalArgumentException("lineNumber must be positive");
        }
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("quantity must be strictly positive");
        }
        if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("unitPrice must be strictly positive");
        }
        // Làm tròn quantity/unitPrice về scale 4 trước rồi mới tính amount để khớp ROUND(quantity * unit_price, 0) trong MySQL (L-09)
        BigDecimal roundedQuantity = quantity.setScale(4, RoundingMode.HALF_UP);
        BigDecimal roundedUnitPrice = unitPrice.setScale(4, RoundingMode.HALF_UP);
        BigDecimal computedAmount = roundedQuantity.multiply(roundedUnitPrice).setScale(0, RoundingMode.HALF_UP);
        if (computedAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Rounded line amount must be strictly positive");
        }
        this.lineNumber = lineNumber;
        this.feeTypeId = feeTypeId;
        this.feeRateId = feeRateId;
        this.descriptionSnapshot = descriptionSnapshot;
        this.calculationMethodSnapshot = calculationMethodSnapshot;
        this.unitOfMeasureSnapshot = unitOfMeasureSnapshot;
        this.quantity = roundedQuantity;
        this.unitPrice = roundedUnitPrice;
        this.amount = computedAmount;
        this.paidAmount = BigDecimal.ZERO;
    }

    void attachTo(InvoiceEntity invoice) {
        this.invoice = invoice;
    }

    public BigDecimal getRemainingAmount() {
        return amount.subtract(paidAmount);
    }

    public void applyPayment(BigDecimal paymentAmount) {
        if (paymentAmount == null || paymentAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("paymentAmount must be strictly positive");
        }
        if (paymentAmount.compareTo(getRemainingAmount()) > 0) {
            throw new IllegalStateException("paymentAmount exceeds remaining line debt");
        }
        this.paidAmount = this.paidAmount.add(paymentAmount);
    }

    public void reversePayment(BigDecimal paymentAmount) {
        if (paymentAmount == null || paymentAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("paymentAmount must be strictly positive");
        }
        if (paymentAmount.compareTo(this.paidAmount) > 0) {
            throw new IllegalStateException("Cannot reverse more than currently paid amount");
        }
        this.paidAmount = this.paidAmount.subtract(paymentAmount);
    }

    public Long getId() { return id; }
    public InvoiceEntity getInvoice() { return invoice; }
    public Integer getLineNumber() { return lineNumber; }
    public Long getFeeTypeId() { return feeTypeId; }
    public Long getFeeRateId() { return feeRateId; }
    public String getDescriptionSnapshot() { return descriptionSnapshot; }
    public CalculationMethod getCalculationMethodSnapshot() { return calculationMethodSnapshot; }
    public String getUnitOfMeasureSnapshot() { return unitOfMeasureSnapshot; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
}
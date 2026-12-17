package com.project.bluemoon.billing.entity;

import com.project.bluemoon.property.api.UnitType;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "invoice")
public class InvoiceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invoice_id")
    private Long id;

    @Column(name = "invoice_number", nullable = false, length = 64, updatable = false)
    private String invoiceNumber;

    @Column(name = "unit_id", nullable = false, updatable = false)
    private Long unitId;

    @Column(name = "billing_month", nullable = false, updatable = false)
    private LocalDate billingMonth;

    @Column(name = "revision_number", nullable = false, updatable = false)
    private Integer revisionNumber;

    @Column(name = "responsibility_id", nullable = false, updatable = false)
    private Long responsibilityId;

    @Column(name = "billed_person_id", nullable = false, updatable = false)
    private Long billedPersonId;

    @Column(name = "billed_person_name_snapshot", nullable = false, length = 200, updatable = false)
    private String billedPersonNameSnapshot;

    @Column(name = "unit_code_snapshot", nullable = false, length = 40, updatable = false)
    private String unitCodeSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type_snapshot", nullable = false, length = 20, updatable = false)
    private UnitType unitTypeSnapshot;

    @Column(name = "billable_area_m2_snapshot", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal billableAreaM2Snapshot;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private InvoiceStatus status;

    @Column(name = "replaces_invoice_id", updatable = false)
    private Long replacesInvoiceId;

    @Column(name = "created_by_account_id", nullable = false, updatable = false)
    private Long createdByAccountId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "issued_by_account_id")
    private Long issuedByAccountId;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "cancelled_by_account_id")
    private Long cancelledByAccountId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", length = 255)
    private String cancellationReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "active_unit_id", insertable = false, updatable = false)
    private Long activeUnitId;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
    @OrderBy("lineNumber ASC")
    private List<InvoiceLineEntity> lines = new ArrayList<>();

    protected InvoiceEntity() {}

    public InvoiceEntity(
            String invoiceNumber,
            Long unitId,
            LocalDate billingMonth,
            int revisionNumber,
            Long responsibilityId,
            Long billedPersonId,
            String billedPersonNameSnapshot,
            String unitCodeSnapshot,
            UnitType unitTypeSnapshot,
            BigDecimal billableAreaM2Snapshot,
            LocalDate dueDate,
            Long replacesInvoiceId,
            Long createdByAccountId,
            Instant createdAt) {
        if (billingMonth == null || billingMonth.getDayOfMonth() != 1) {
            throw new IllegalArgumentException("billingMonth must be the 1st day of month");
        }
        if (dueDate == null || dueDate.isBefore(billingMonth)) {
            throw new IllegalArgumentException("dueDate must be on or after billingMonth");
        }
        if (revisionNumber <= 0) {
            throw new IllegalArgumentException("revisionNumber must be positive");
        }
        if ((revisionNumber == 1 && replacesInvoiceId != null)
                || (revisionNumber > 1 && replacesInvoiceId == null)) {
            throw new IllegalArgumentException("Invalid revision/replacement invariant");
        }
        this.invoiceNumber = invoiceNumber;
        this.unitId = unitId;
        this.billingMonth = billingMonth;
        this.revisionNumber = revisionNumber;
        this.responsibilityId = responsibilityId;
        this.billedPersonId = billedPersonId;
        this.billedPersonNameSnapshot = billedPersonNameSnapshot;
        this.unitCodeSnapshot = unitCodeSnapshot;
        this.unitTypeSnapshot = unitTypeSnapshot;
        this.billableAreaM2Snapshot = billableAreaM2Snapshot;
        this.dueDate = dueDate;
        this.status = InvoiceStatus.DRAFT;
        this.replacesInvoiceId = replacesInvoiceId;
        this.createdByAccountId = createdByAccountId;
        this.createdAt = createdAt;
    }

    public void updateDraftDueDate(LocalDate dueDate) {
        if (this.status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT invoice can be updated");
        }
        if (dueDate == null || dueDate.isBefore(this.billingMonth)) {
            throw new IllegalArgumentException("dueDate must be on or after billingMonth");
        }
        this.dueDate = dueDate;
    }

    public void clearLines() {
        if (this.status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT invoice lines can be modified");
        }
        this.lines.clear();
    }

    public void addLine(InvoiceLineEntity line) {
        if (this.status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT invoice lines can be modified");
        }
        line.attachTo(this);
        this.lines.add(line);
    }

    public void issue(long actorAccountId, Instant issuedAt) {
        if (this.status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT invoice can be issued");
        }
        if (this.lines.isEmpty()) {
            throw new IllegalStateException("Cannot issue an empty invoice");
        }
        if (issuedAt == null) {
            throw new IllegalArgumentException("issuedAt is required");
        }
        this.status = InvoiceStatus.ISSUED;
        this.issuedByAccountId = actorAccountId;
        this.issuedAt = issuedAt;
    }

    public void cancel(long actorAccountId, Instant cancelledAt, String reason) {
        if (this.status == InvoiceStatus.CANCELLED) {
            throw new IllegalStateException("Invoice is already cancelled");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("cancellation reason is required");
        }
        if (cancelledAt == null) {
            throw new IllegalArgumentException("cancelledAt is required");
        }
        this.status = InvoiceStatus.CANCELLED;
        this.cancelledByAccountId = actorAccountId;
        this.cancelledAt = cancelledAt;
        this.cancellationReason = reason.trim();
    }

    public BigDecimal getTotalAmount() {
        return lines.stream()
                .map(InvoiceLineEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalPaidAmount() {
        return lines.stream()
                .map(InvoiceLineEntity::getPaidAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getRemainingAmount() {
        return getTotalAmount().subtract(getTotalPaidAmount());
    }

    public boolean hasAnyPayment() {
        return getTotalPaidAmount().compareTo(BigDecimal.ZERO) > 0;
    }

    public InvoicePaymentStatus getPaymentStatus() {
        BigDecimal total = getTotalAmount();
        BigDecimal paid = getTotalPaidAmount();
        if (paid.compareTo(BigDecimal.ZERO) <= 0) {
            return InvoicePaymentStatus.UNPAID;
        }
        if (paid.compareTo(total) >= 0) {
            return InvoicePaymentStatus.PAID;
        }
        return InvoicePaymentStatus.PARTIALLY_PAID;
    }

    public Long getId() { return id; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public Long getUnitId() { return unitId; }
    public LocalDate getBillingMonth() { return billingMonth; }
    public Integer getRevisionNumber() { return revisionNumber; }
    public Long getResponsibilityId() { return responsibilityId; }
    public Long getBilledPersonId() { return billedPersonId; }
    public String getBilledPersonNameSnapshot() { return billedPersonNameSnapshot; }
    public String getUnitCodeSnapshot() { return unitCodeSnapshot; }
    public UnitType getUnitTypeSnapshot() { return unitTypeSnapshot; }
    public BigDecimal getBillableAreaM2Snapshot() { return billableAreaM2Snapshot; }
    public LocalDate getDueDate() { return dueDate; }
    public InvoiceStatus getStatus() { return status; }
    public Long getReplacesInvoiceId() { return replacesInvoiceId; }
    public Long getCreatedByAccountId() { return createdByAccountId; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getIssuedByAccountId() { return issuedByAccountId; }
    public Instant getIssuedAt() { return issuedAt; }
    public Long getCancelledByAccountId() { return cancelledByAccountId; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancellationReason() { return cancellationReason; }
    public Long getVersion() { return version; }
    public Long getActiveUnitId() { return activeUnitId; }
    public List<InvoiceLineEntity> getLines() { return Collections.unmodifiableList(lines); }
}
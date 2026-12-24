package com.project.bluemoon.billing.service;

import com.project.bluemoon.billing.api.BillableFeeLineSnapshot;
import com.project.bluemoon.billing.api.InvoiceCancelledEvent;
import com.project.bluemoon.billing.api.InvoiceIssuedEvent;
import com.project.bluemoon.billing.api.FeeAllocationCommand;
import com.project.bluemoon.billing.api.FeeReceiptAllocation;
import com.project.bluemoon.billing.dto.request.CancelInvoiceRequest;
import com.project.bluemoon.billing.dto.request.CreateInvoiceRequest;
import com.project.bluemoon.billing.dto.request.GenerateMonthlyInvoicesRequest;
import com.project.bluemoon.billing.dto.request.InvoiceLineInput;
import com.project.bluemoon.billing.dto.request.ReplaceInvoiceRequest;
import com.project.bluemoon.billing.dto.request.UpdateInvoiceRequest;
import com.project.bluemoon.billing.dto.response.InvoiceLineResponse;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.dto.response.MonthlyInvoiceGenerationResponse;
import com.project.bluemoon.billing.dto.response.SkippedUnitGeneration;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.FeeRateEntity;
import com.project.bluemoon.billing.entity.FeeTypeEntity;
import com.project.bluemoon.billing.entity.QuantitySource;
import com.project.bluemoon.residency.api.ParkingCardLookup;
import com.project.bluemoon.residency.api.UnitVehicleCounts;
import com.project.bluemoon.billing.entity.InvoiceEntity;
import com.project.bluemoon.billing.entity.InvoiceLineEntity;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.billing.repository.FeeRateRepository;
import com.project.bluemoon.billing.repository.FeeTypeRepository;
import com.project.bluemoon.billing.repository.InvoiceLineRepository;
import com.project.bluemoon.billing.repository.InvoiceRepository;
import com.project.bluemoon.billing.repository.InvoiceSpecifications;
import com.project.bluemoon.property.api.BillingRecipient;
import com.project.bluemoon.property.api.PropertyBillingLookup;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class InvoiceService {
    private static final Logger log = LoggerFactory.getLogger(InvoiceService.class);
    private static final UnitVehicleCounts NO_VEHICLES = new UnitVehicleCounts(0, 0);
    private static final DateTimeFormatter MONTH_NUMBER_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");

    private final InvoiceRepository invoices;
    private final InvoiceLineRepository invoiceLines;
    private final FeeTypeRepository feeTypes;
    private final FeeRateRepository feeRates;
    private final PropertyBillingLookup propertyBillingLookup;
    private final BillingPersonLookup billingPersonLookup;
    private final BillingActorAccess billingActorAccess;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final ParkingCardLookup parkingCards;
    private final TransactionTemplate newUnitTx;


    public InvoiceService(
            InvoiceRepository invoices,
            InvoiceLineRepository invoiceLines,
            FeeTypeRepository feeTypes,
            FeeRateRepository feeRates,
            PropertyBillingLookup propertyBillingLookup,
            BillingPersonLookup billingPersonLookup,
            BillingActorAccess billingActorAccess,
            Clock clock,
            ApplicationEventPublisher eventPublisher,
            ParkingCardLookup parkingCards) {
        this(invoices, invoiceLines, feeTypes, feeRates, propertyBillingLookup,
                billingPersonLookup, billingActorAccess, clock, eventPublisher, parkingCards, null);
    }

    @Autowired
    public InvoiceService(
            InvoiceRepository invoices,
            InvoiceLineRepository invoiceLines,
            FeeTypeRepository feeTypes,
            FeeRateRepository feeRates,
            PropertyBillingLookup propertyBillingLookup,
            BillingPersonLookup billingPersonLookup,
            BillingActorAccess billingActorAccess,
            Clock clock,
            ApplicationEventPublisher eventPublisher,
            ParkingCardLookup parkingCards,
            PlatformTransactionManager transactionManager) {
        this.invoices = invoices;
        this.invoiceLines = invoiceLines;
        this.feeTypes = feeTypes;
        this.feeRates = feeRates;
        this.propertyBillingLookup = propertyBillingLookup;
        this.billingPersonLookup = billingPersonLookup;
        this.billingActorAccess = billingActorAccess;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
        this.parkingCards = parkingCards;
        if (transactionManager != null) {
            TransactionTemplate tpl = new TransactionTemplate(transactionManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.newUnitTx = tpl;
        } else {
            this.newUnitTx = null;
        }
    }

    @Transactional
    public InvoiceResponse createDraft(CreateInvoiceRequest request) {
        // [NEED-TEAM-AGREEMENT: M8] Quyền tạo/lập hóa đơn thuộc ACCOUNTANT (ACTIVE)
        long actorId = requireAccountantActorId();
        YearMonth billingMonth = request.billingMonth();
        LocalDate monthStart = billingMonth.atDay(1);
        validateDueDate(monthStart, request.dueDate());

        // Khóa FOR SHARE trên unit để tuần tự hóa với chuyển nhượng/đóng kỳ chịu phí trong cùng transaction
        BillingRecipient recipient = propertyBillingLookup
                .findBillingRecipientForMonthForShare(request.unitId(), billingMonth)
                .orElseThrow(() -> new ConflictException(
                        BillingErrors.UNIT_NO_BILLING_RESPONSIBILITY,
                        "Active unit has no billing responsibility on the 1st day of billingMonth"));

        if (invoices.existsByUnitIdAndBillingMonthAndStatusIn(
                request.unitId(), monthStart, List.of(InvoiceStatus.DRAFT, InvoiceStatus.ISSUED))) {
            throw new ConflictException(
                    BillingErrors.INVOICE_ALREADY_EXISTS_FOR_MONTH,
                    "An active (DRAFT or ISSUED) invoice already exists for this unit and billingMonth");
        }
        Optional<InvoiceEntity> priorRevision =
                invoices.findTopByUnitIdAndBillingMonthOrderByRevisionNumberDesc(
                        request.unitId(), monthStart);
        if (priorRevision.isPresent()) {
            // [NEED-TEAM-AGREEMENT: M7] Đã có bản CANCELLED trong tháng -> bắt buộc dùng /replace để giữ chuỗi revision_number
            throw new ConflictException(
                    BillingErrors.INVOICE_MONTH_REQUIRES_REPLACEMENT,
                    "A cancelled invoice already exists for this month; use /replace on invoice "
                            + priorRevision.get().getId());
        }

        String billedPersonName = billingPersonLookup.resolvePersonNameSnapshot(recipient.responsiblePersonId());

        // [NEED-TEAM-AGREEMENT: M5] Quy tắc đánh số invoice_number
        String invoiceNumber = buildInvoiceNumber(billingMonth, recipient.unitCode(), 1);
        InvoiceEntity invoice = new InvoiceEntity(
                invoiceNumber,
                recipient.unitId(),
                monthStart,
                1,
                recipient.responsibilityId(),
                recipient.responsiblePersonId(),
                billedPersonName,
                recipient.unitCode(),
                recipient.unitType(),
                recipient.billableAreaM2(),
                request.dueDate(),
                null,
                actorId,
                clock.instant());

        List<InvoiceLineEntity> builtLines =
                buildLinesFromInputs(request.lines(), recipient, monthStart);
        for (InvoiceLineEntity line : builtLines) {
            invoice.addLine(line);
        }

        InvoiceEntity saved = saveInvoiceWithUniqueGuard(invoice);
        return toInvoiceResponse(saved);
    }

    // Mỗi căn hộ chạy trong transaction REQUIRES_NEW riêng để 1 căn xung đột/lỗi không rollback cả lô.
    public MonthlyInvoiceGenerationResponse generateMonthlyBatch(
            GenerateMonthlyInvoicesRequest request) {
        long actorId = requireAccountantActorId();
        YearMonth billingMonth = request.billingMonth();
        LocalDate monthStart = billingMonth.atDay(1);
        validateDueDate(monthStart, request.dueDate());

        List<FeeTypeEntity> mandatoryActiveTypes =
                feeTypes.findAllByMandatoryTrueAndActiveTrueOrderByIdAsc().stream()
                        .filter(ft -> ft.getCalculationMethod() == CalculationMethod.AREA_RATE
                                || ft.getCalculationMethod() == CalculationMethod.FIXED
                                || (ft.getCalculationMethod() == CalculationMethod.QUANTITY_RATE
                                    && ft.getQuantitySource() != QuantitySource.MANUAL))
                        .toList();
        if (mandatoryActiveTypes.isEmpty()) {
            throw new BusinessException(
                    BillingErrors.INVOICE_EMPTY_LINES,
                    "No mandatory active fee types support automatic invoicing");
        }

        List<Long> feeTypeIds = mandatoryActiveTypes.stream().map(FeeTypeEntity::getId).toList();
        Map<FeeRateKey, FeeRateEntity> effectiveRatesByTypeAndUnitType =
                feeRates.findAllEffectiveRatesForTypesOnDate(feeTypeIds, monthStart).stream()
                        .collect(Collectors.toMap(
                                r -> new FeeRateKey(r.getFeeTypeId(), r.getUnitType()),
                                Function.identity()));

        List<UnitSummary> activeUnits = propertyBillingLookup.findAllActiveUnits();
        if (activeUnits.isEmpty()) {
            return new MonthlyInvoiceGenerationResponse(
                    billingMonth, 0, 0, 0, List.of(), List.of());
        }

        Set<Long> unitsWithActiveInvoice = new HashSet<>(
                invoices.findUnitIdsByBillingMonthAndStatusIn(
                        monthStart, List.of(InvoiceStatus.DRAFT, InvoiceStatus.ISSUED)));
        Set<Long> unitsWithCancelledInvoice = new HashSet<>(
                invoices.findUnitIdsByBillingMonthAndStatusIn(
                        monthStart, List.of(InvoiceStatus.CANCELLED)));

        List<Long> candidateUnitIds = activeUnits.stream()
                .map(UnitSummary::id)
                .filter(id -> !unitsWithActiveInvoice.contains(id)
                        && !unitsWithCancelledInvoice.contains(id))
                .toList();

        Map<Long, UnitVehicleCounts> vehicleCounts = mandatoryActiveTypes.stream()
                .anyMatch(type -> type.getQuantitySource() != QuantitySource.MANUAL)
                ? parkingCards.countEffectiveCardsByUnitOn(candidateUnitIds, monthStart) : Map.of();

        Map<Long, BillingRecipient> preloadedRecipients =
                propertyBillingLookup.findBillingRecipientsForMonth(candidateUnitIds, billingMonth);

        Set<Long> personIds = preloadedRecipients.values().stream()
                .map(BillingRecipient::responsiblePersonId)
                .collect(Collectors.toSet());
        Map<Long, String> personNamesById = personIds.isEmpty()
                ? Map.of()
                : billingPersonLookup.resolvePersonNameSnapshots(personIds);

        List<InvoiceSummaryResponse> created = new ArrayList<>();
        List<SkippedUnitGeneration> skipped = new ArrayList<>();
        Instant now = clock.instant();

        for (UnitSummary unit : activeUnits) {
            if (unitsWithActiveInvoice.contains(unit.id())) {
                skipped.add(new SkippedUnitGeneration(
                        unit.id(),
                        unit.unitCode(),
                        "SKIPPED_ALREADY_EXISTS",
                        "Active invoice already exists for this billingMonth"));
                continue;
            }
            if (unitsWithCancelledInvoice.contains(unit.id())) {
                skipped.add(new SkippedUnitGeneration(
                        unit.id(),
                        unit.unitCode(),
                        "SKIPPED_REQUIRES_MANUAL_REPLACEMENT",
                        "Cancelled invoice exists for this billingMonth; use /replace"));
                continue;
            }
            if (!preloadedRecipients.containsKey(unit.id())) {
                skipped.add(new SkippedUnitGeneration(
                        unit.id(),
                        unit.unitCode(),
                        "SKIPPED_MISSING_RESPONSIBILITY",
                        "No billing responsibility effective on day 1 of billingMonth"));
                continue;
            }

            try {
                UnitGenerationOutcome outcome = runInNewUnitTx(() -> generateSingleUnit(
                        unit,
                        billingMonth,
                        monthStart,
                        request.dueDate(),
                        request.issueImmediately(),
                        mandatoryActiveTypes,
                        effectiveRatesByTypeAndUnitType,
                        vehicleCounts,
                        personNamesById,
                        actorId,
                        now));
                if (outcome.created() != null) {
                    created.add(outcome.created());
                } else if (outcome.skipped() != null) {
                    skipped.add(outcome.skipped());
                }
            } catch (ConflictException ex) {
                String reason = BillingErrors.INVOICE_MONTH_REQUIRES_REPLACEMENT.equals(ex.getCode())
                        ? "SKIPPED_REQUIRES_MANUAL_REPLACEMENT"
                        : "SKIPPED_ALREADY_EXISTS";
                log.warn("Batch invoice generation skipped unit {} ({}): {}", unit.id(), reason, ex.getMessage());
                skipped.add(new SkippedUnitGeneration(unit.id(), unit.unitCode(), reason, ex.getMessage()));
            }
        }

        return new MonthlyInvoiceGenerationResponse(
                billingMonth,
                activeUnits.size(),
                created.size(),
                skipped.size(),
                created,
                skipped);
    }

    private UnitGenerationOutcome runInNewUnitTx(java.util.function.Supplier<UnitGenerationOutcome> action) {
        if (newUnitTx == null || TransactionSynchronizationManager.isActualTransactionActive()) {
            return action.get();
        }
        return newUnitTx.execute(status -> action.get());
    }

    private UnitGenerationOutcome generateSingleUnit(
            UnitSummary unit,
            YearMonth billingMonth,
            LocalDate monthStart,
            LocalDate dueDate,
            boolean issueImmediately,
            List<FeeTypeEntity> mandatoryActiveTypes,
            Map<FeeRateKey, FeeRateEntity> effectiveRatesByTypeAndUnitType,
            Map<Long, UnitVehicleCounts> vehicleCounts,
            Map<Long, String> personNamesById,
            long actorId,
            Instant now) {
        // Khóa FOR SHARE trên từng căn đủ điều kiện theo thứ tự unitId ASC để chống race với transferOwnership
        Optional<BillingRecipient> lockedRecipientOpt =
                propertyBillingLookup.findBillingRecipientForMonthForShare(unit.id(), billingMonth);
        if (lockedRecipientOpt.isEmpty()) {
            return UnitGenerationOutcome.skip(new SkippedUnitGeneration(
                    unit.id(),
                    unit.unitCode(),
                    "SKIPPED_MISSING_RESPONSIBILITY",
                    "No billing responsibility effective on day 1 of billingMonth"));
        }
        BillingRecipient recipient = lockedRecipientOpt.get();

        // Kiểm tra đủ đơn giá cho TẤT CẢ loại phí bắt buộc (L-09: thiếu đơn giá thì không lập)
        List<InvoiceLineEntity> matchedLines = new ArrayList<>(mandatoryActiveTypes.size());
        UnitVehicleCounts counts = vehicleCounts.getOrDefault(unit.id(), NO_VEHICLES);
        String missingRateFeeCode = null;
        for (FeeTypeEntity ft : mandatoryActiveTypes) {
            BigDecimal quantity = switch (ft.getQuantitySource()) {
                case HOUSEHOLD_MOTORBIKE -> BigDecimal.valueOf(counts.motorbikeCount());
                case HOUSEHOLD_CAR -> BigDecimal.valueOf(counts.carCount());
                case MANUAL -> ft.getCalculationMethod() == CalculationMethod.AREA_RATE
                        ? recipient.billableAreaM2() : BigDecimal.ONE;
            };
            if (ft.getQuantitySource() != QuantitySource.MANUAL && quantity.signum() == 0) {
                continue;
            }
            FeeRateEntity rate = effectiveRatesByTypeAndUnitType.get(
                    new FeeRateKey(ft.getId(), recipient.unitType()));
            if (rate == null) {
                missingRateFeeCode = ft.getFeeCode();
                break;
            }
            matchedLines.add(new InvoiceLineEntity(matchedLines.size() + 1, ft.getId(), rate.getId(),
                    ft.getFeeName(), ft.getCalculationMethod(), ft.getUnitOfMeasure(), quantity, rate.getUnitPrice()));
        }
        if (missingRateFeeCode != null) {
            return UnitGenerationOutcome.skip(new SkippedUnitGeneration(
                    unit.id(),
                    recipient.unitCode(),
                    "SKIPPED_MISSING_FEE_RATE",
                    "Missing fee rate for feeCode " + missingRateFeeCode
                            + " and unitType " + recipient.unitType()));
        }

        if (matchedLines.isEmpty()) {
            return UnitGenerationOutcome.skip(new SkippedUnitGeneration(
                    unit.id(),
                    recipient.unitCode(),
                    "SKIPPED_NO_APPLICABLE_FEE_LINES",
                    "No mandatory fee applies to this unit for the billing month"));
        }

        String billedPersonName = personNamesById.get(recipient.responsiblePersonId());
        if (billedPersonName == null) {
            billedPersonName = billingPersonLookup.resolvePersonNameSnapshot(recipient.responsiblePersonId());
        }

        String invoiceNumber = buildInvoiceNumber(billingMonth, recipient.unitCode(), 1);
        InvoiceEntity invoice = new InvoiceEntity(
                invoiceNumber,
                recipient.unitId(),
                monthStart,
                1,
                recipient.responsibilityId(),
                recipient.responsiblePersonId(),
                billedPersonName,
                recipient.unitCode(),
                recipient.unitType(),
                recipient.billableAreaM2(),
                dueDate,
                null,
                actorId,
                now);

        matchedLines.forEach(invoice::addLine);

        if (issueImmediately) {
            invoice.issue(actorId, now);
        }
        InvoiceEntity saved = saveInvoiceWithUniqueGuard(invoice);
        publishIssuedNotificationIfIssued(saved);
        return UnitGenerationOutcome.create(toInvoiceSummary(saved));
    }

    private record UnitGenerationOutcome(InvoiceSummaryResponse created, SkippedUnitGeneration skipped) {
        static UnitGenerationOutcome create(InvoiceSummaryResponse created) {
            return new UnitGenerationOutcome(created, null);
        }

        static UnitGenerationOutcome skip(SkippedUnitGeneration skipped) {
            return new UnitGenerationOutcome(null, skipped);
        }
    }

    @Transactional
    public InvoiceResponse updateDraft(long invoiceId, UpdateInvoiceRequest request) {
        requireAccountantActorId();
        InvoiceEntity invoice = invoices.lockById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (!Objects.equals(invoice.getVersion(), request.version())) {
            throw new ConflictException(
                    BillingErrors.INVOICE_VERSION_CONFLICT,
                    "Invoice was modified by another request");
        }
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new ConflictException(
                    BillingErrors.INVOICE_NOT_DRAFT,
                    "Only DRAFT invoice can be modified");
        }

        LocalDate monthStart = invoice.getBillingMonth();
        validateDueDate(monthStart, request.dueDate());

        YearMonth billingMonth = YearMonth.from(monthStart);
        BillingRecipient recipient = propertyBillingLookup
                .findBillingRecipientForMonthForShare(invoice.getUnitId(), billingMonth)
                .filter(r -> r.responsibilityId().equals(invoice.getResponsibilityId()))
                .orElseThrow(() -> new ConflictException(
                        BillingErrors.UNIT_NO_BILLING_RESPONSIBILITY,
                        "Day-1 billing responsibility changed; delete draft and recreate"));

        List<InvoiceLineEntity> newLines =
                buildLinesFromInputs(request.lines(), recipient, monthStart);

        invoice.updateDraftDueDate(request.dueDate());
        // Xóa tường minh và flush các dòng cũ trước khi INSERT các dòng mới để tránh đụng uq_invoice_line_number
        List<InvoiceLineEntity> existingLines = new ArrayList<>(invoice.getLines());
        invoice.clearLines();
        if (!existingLines.isEmpty()) {
            invoiceLines.deleteAll(existingLines);
            invoiceLines.flush();
        }

        for (InvoiceLineEntity line : newLines) {
            invoice.addLine(line);
        }
        return toInvoiceResponse(invoices.saveAndFlush(invoice));
    }

    @Transactional
    public void deleteDraft(long invoiceId) {
        // [NEED-TEAM-AGREEMENT: M7] Hỗ trợ xóa cứng hóa đơn đang DRAFT (không cho xóa ISSUED/CANCELLED)
        requireAccountantActorId();
        InvoiceEntity invoice = invoices.lockById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new ConflictException(
                    BillingErrors.INVOICE_NOT_DRAFT,
                    "Only DRAFT invoice can be deleted");
        }
        invoices.delete(invoice);
        invoices.flush();
    }

    @Transactional
    public InvoiceResponse issue(long invoiceId) {
        long actorId = requireAccountantActorId();
        InvoiceEntity invoice = invoices.lockById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new ConflictException(
                    BillingErrors.INVOICE_NOT_DRAFT,
                    "Only DRAFT invoice can be issued");
        }
        if (invoice.getLines().isEmpty()) {
            throw new ConflictException(
                    BillingErrors.INVOICE_EMPTY_LINES,
                    "Cannot issue an invoice without lines");
        }
        YearMonth billingMonth = YearMonth.from(invoice.getBillingMonth());
        propertyBillingLookup
                .findBillingRecipientForMonthForShare(invoice.getUnitId(), billingMonth)
                .filter(r -> r.responsibilityId().equals(invoice.getResponsibilityId()))
                .orElseThrow(() -> new ConflictException(
                        BillingErrors.UNIT_NO_BILLING_RESPONSIBILITY,
                        "Day-1 billing responsibility is missing or changed"));

        invoice.issue(actorId, clock.instant());
        InvoiceEntity saved = invoices.saveAndFlush(invoice);
        publishIssuedNotificationIfIssued(saved);
        return toInvoiceResponse(saved);
    }

    @Transactional
    public InvoiceResponse cancel(long invoiceId, CancelInvoiceRequest request) {
        long actorId = requireAccountantActorId();
        InvoiceEntity invoice = invoices.lockById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException(
                    BillingErrors.INVOICE_ALREADY_CANCELLED,
                    "Invoice is already cancelled");
        }
        // Chặn hủy khi đã có khoản thu hợp lệ (L-08)
        if (invoice.hasAnyPayment()) {
            throw new ConflictException(
                    BillingErrors.INVOICE_HAS_PAYMENTS,
                    "Cannot cancel an invoice that already has valid payments");
        }
        invoice.cancel(actorId, clock.instant(), request.reason());
        InvoiceEntity saved = invoices.saveAndFlush(invoice);
        eventPublisher.publishEvent(new InvoiceCancelledEvent(saved.getId()));
        return toInvoiceResponse(saved);
    }

    @Transactional
    public InvoiceResponse replace(long invoiceId, ReplaceInvoiceRequest request) {
        long actorId = requireAccountantActorId();
        InvoiceEntity previous = invoices.lockById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (previous.getStatus() == InvoiceStatus.DRAFT) {
            throw new ConflictException(
                    BillingErrors.INVOICE_NOT_REPLACEABLE_STATE,
                    "DRAFT invoice should be edited directly via PUT rather than replaced");
        }
        if (previous.hasAnyPayment()) {
            throw new ConflictException(
                    BillingErrors.INVOICE_HAS_PAYMENTS,
                    "Cannot replace an invoice that already has valid payments");
        }

        LocalDate monthStart = previous.getBillingMonth();
        YearMonth billingMonth = YearMonth.from(monthStart);
        validateDueDate(monthStart, request.dueDate());

        Instant now = clock.instant();
        if (previous.getStatus() == InvoiceStatus.ISSUED) {
            if (request.cancellationReason() == null || request.cancellationReason().isBlank()) {
                throw new BusinessException(
                        BillingErrors.INVOICE_LINE_INVALID_INPUT,
                        "cancellationReason is required when replacing an ISSUED invoice");
            }
            previous.cancel(actorId, now, request.cancellationReason());
            // Flush để nhả khóa duy nhất uq_invoice_active_month (active_unit_id, billing_month) trước khi chèn bản mới
            invoices.saveAndFlush(previous);
            eventPublisher.publishEvent(new InvoiceCancelledEvent(previous.getId()));
        }

        BillingRecipient recipient = propertyBillingLookup
                .findBillingRecipientForMonthForShare(previous.getUnitId(), billingMonth)
                .orElseThrow(() -> new ConflictException(
                        BillingErrors.UNIT_NO_BILLING_RESPONSIBILITY,
                        "Active unit has no billing responsibility on day 1 of billingMonth"));
        String billedPersonName = billingPersonLookup.resolvePersonNameSnapshot(recipient.responsiblePersonId());

        int nextRevision = previous.getRevisionNumber() + 1;
        String nextNumber = buildInvoiceNumber(billingMonth, recipient.unitCode(), nextRevision);
        InvoiceEntity replacement = new InvoiceEntity(
                nextNumber,
                recipient.unitId(),
                monthStart,
                nextRevision,
                recipient.responsibilityId(),
                recipient.responsiblePersonId(),
                billedPersonName,
                recipient.unitCode(),
                recipient.unitType(),
                recipient.billableAreaM2(),
                request.dueDate(),
                previous.getId(),
                actorId,
                now);

        List<InvoiceLineEntity> builtLines =
                buildLinesFromInputs(request.lines(), recipient, monthStart);
        for (InvoiceLineEntity line : builtLines) {
            replacement.addLine(line);
        }
        if (request.issueImmediately()) {
            replacement.issue(actorId, now);
        }

        InvoiceEntity saved = saveInvoiceWithUniqueGuard(replacement);
        publishIssuedNotificationIfIssued(saved);
        return toInvoiceResponse(saved);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(long invoiceId) {
        BillingActorAccess.BillingActor actor = billingActorAccess.requireInvoiceViewer();
        InvoiceEntity invoice = invoices.findDetailedById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));

        if (!actor.staff()) {
            // Kiểm tra chặt L-07: USER chỉ xem hóa đơn ISSUED/CANCELLED có billed_person_id == personId của mình
            if (actor.personId() == null
                    || !actor.personId().equals(invoice.getBilledPersonId())
                    || invoice.getStatus() == InvoiceStatus.DRAFT) {
                throw new AccessDeniedException("You do not have permission to view this invoice");
            }
        }
        return toInvoiceResponse(invoice);
    }

    @Transactional(readOnly = true)
    public long getInvoiceBilledPersonId(long invoiceId) {
        InvoiceEntity invoice = invoices.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        return invoice.getBilledPersonId();
    }

    @Transactional(readOnly = true)
    public List<BillableFeeLineSnapshot> findUnpaidFeeLinesForInvoice(
            long invoiceId, Long requiredBilledPersonId) {
        InvoiceEntity invoice = invoices.findDetailedById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        if (requiredBilledPersonId != null
                && (invoice.getBilledPersonId() == null
                        || !requiredBilledPersonId.equals(invoice.getBilledPersonId()))) {
            throw new AccessDeniedException(
                    "Resident can only pay invoices billed to their own profile");
        }
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            throw new ConflictException(
                    BillingErrors.INVOICE_NOT_PAYABLE,
                    "Only ISSUED invoices can be paid");
        }
        return invoice.getLines().stream()
                .filter(l -> l.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator.comparingInt(InvoiceLineEntity::getLineNumber))
                .map(l -> new BillableFeeLineSnapshot(
                        invoice.getId(),
                        invoice.getInvoiceNumber(),
                        l.getId(),
                        invoice.getBilledPersonId(),
                        l.getDescriptionSnapshot(),
                        l.getRemainingAmount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceSummaryResponse> search(
            Long unitId,
            Long billedPersonId,
            YearMonth billingMonth,
            InvoiceStatus status,
            String unitCode,
            int page,
            int size) {
        BillingActorAccess.BillingActor actor = billingActorAccess.requireInvoiceViewer();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(BillingErrors.INVALID_PAGE, "Page or size is invalid");
        }

        Long effectivePersonId = billedPersonId;
        Collection<InvoiceStatus> allowedStatuses = null;
        if (!actor.staff()) {
            if (actor.personId() == null) {
                throw new AccessDeniedException("Verified person profile is required");
            }
            // [NEED-TEAM-AGREEMENT: M8] Ép scope L-07 cho USER: không cho xem hộ người khác và ẩn hóa đơn DRAFT
            if (billedPersonId != null && !billedPersonId.equals(actor.personId())) {
                throw new AccessDeniedException("USER can only search own invoices");
            }
            effectivePersonId = actor.personId();
            if (status == InvoiceStatus.DRAFT) {
                return new PageResponse<>(List.of(), page, size, 0L, 0);
            }
            if (status == null) {
                allowedStatuses = List.of(InvoiceStatus.ISSUED, InvoiceStatus.CANCELLED);
            }
        }

        LocalDate monthStart = billingMonth != null ? billingMonth.atDay(1) : null;
        Specification<InvoiceEntity> spec = InvoiceSpecifications.matches(
                unitId, effectivePersonId, monthStart, status, allowedStatuses, unitCode);
        Page<InvoiceEntity> pageResult = invoices.findAll(
                spec,
                PageRequest.of(
                        page,
                        size,
                        Sort.by(Sort.Direction.DESC, "billingMonth")
                                .and(Sort.by(Sort.Direction.DESC, "id"))));

        if (pageResult.isEmpty()) {
            return new PageResponse<>(
                    List.of(),
                    pageResult.getNumber(),
                    pageResult.getSize(),
                    pageResult.getTotalElements(),
                    pageResult.getTotalPages());
        }

        // Nạp lines chỉ bằng 1 query cho cả trang (tránh N+1)
        List<Long> invoiceIds = pageResult.getContent().stream().map(InvoiceEntity::getId).toList();
        Map<Long, InvoiceEntity> hydratedById = invoices.findAllWithLinesByIdIn(invoiceIds).stream()
                .collect(Collectors.toMap(InvoiceEntity::getId, Function.identity()));
        List<InvoiceSummaryResponse> items = pageResult.getContent().stream()
                .map(stub -> toInvoiceSummary(hydratedById.getOrDefault(stub.getId(), stub)))
                .toList();

        return new PageResponse<>(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<InvoiceSummaryResponse> searchForExport(
            Long unitId,
            Long billedPersonId,
            YearMonth billingMonth,
            InvoiceStatus status,
            String unitCode) {
        billingActorAccess.requireStaffViewerAccountId();
        LocalDate monthStart = billingMonth != null ? billingMonth.atDay(1) : null;
        Specification<InvoiceEntity> spec = InvoiceSpecifications.matches(
                unitId, billedPersonId, monthStart, status, null, unitCode);
        Page<InvoiceEntity> matchedPage = invoices.findAll(
                spec,
                PageRequest.of(
                        0,
                        5000,
                        Sort.by(Sort.Direction.DESC, "billingMonth")
                                .and(Sort.by(Sort.Direction.ASC, "unitCodeSnapshot"))
                                .and(Sort.by(Sort.Direction.DESC, "id"))));
        if (matchedPage.hasNext()) {
            throw new BusinessException(
                    "EXPORT_LIMIT_EXCEEDED",
                    "Export matches more than 5,000 invoices; please narrow the filter criteria");
        }
        List<InvoiceEntity> matched = matchedPage.getContent();
        if (matched.isEmpty()) {
            return List.of();
        }
        List<Long> invoiceIds = matched.stream().map(InvoiceEntity::getId).toList();
        Map<Long, InvoiceEntity> hydratedById = invoices.findAllWithLinesByIdIn(invoiceIds).stream()
                .collect(Collectors.toMap(InvoiceEntity::getId, Function.identity()));
        return matched.stream()
                .map(stub -> toInvoiceSummary(hydratedById.getOrDefault(stub.getId(), stub)))
                .toList();
    }

    /**
     * Contract nội bộ cho module {@code collection} phân bổ tiền thu vào từng dòng hóa đơn.
     * Bắt buộc chạy trong transaction đang mở của {@code collection}; khóa {@code FOR UPDATE}
     * theo thứ tự {@code invoice_id ASC} rồi {@code invoice_line_id ASC} để chống deadlock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<FeeReceiptAllocation> allocateFeeReceipts(List<FeeAllocationCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            throw new BusinessException(
                    BillingErrors.INVALID_ALLOCATION_AMOUNT,
                    "Fee allocation commands must not be empty");
        }
        Map<Long, BigDecimal> requestedByLineId = validateAndMapCommands(commands);

        List<InvoiceLineRepository.LineInvoiceId> lineInvoiceIds =
                invoiceLines.findInvoiceIdsByLineIdIn(requestedByLineId.keySet());
        if (lineInvoiceIds.size() != requestedByLineId.size()) {
            throw new ResourceNotFoundException("InvoiceLine", "ids", requestedByLineId.keySet());
        }

        // Khóa FOR UPDATE trên invoice trước, sau đó trên invoice_line (cùng tăng dần theo ID)
        Set<Long> sortedInvoiceIds = new TreeSet<>();
        for (InvoiceLineRepository.LineInvoiceId ids : lineInvoiceIds) {
            sortedInvoiceIds.add(ids.getInvoiceId());
        }
        Map<Long, InvoiceEntity> lockedInvoices =
                invoices.lockAllByIdInOrderByIdAsc(sortedInvoiceIds).stream()
                        .collect(Collectors.toMap(InvoiceEntity::getId, Function.identity()));

        Set<Long> sortedLineIds = new TreeSet<>(requestedByLineId.keySet());
        Map<Long, InvoiceLineEntity> lockedLines =
                invoiceLines.lockAllByIdInOrderByIdAsc(sortedLineIds).stream()
                        .collect(Collectors.toMap(InvoiceLineEntity::getId, Function.identity()));

        List<FeeReceiptAllocation> results = new ArrayList<>(commands.size());
        for (FeeAllocationCommand cmd : commands) {
            InvoiceLineEntity line = lockedLines.get(cmd.invoiceLineId());
            if (line == null) {
                throw new ResourceNotFoundException("InvoiceLine", "id", cmd.invoiceLineId());
            }
            InvoiceEntity invoice = lockedInvoices.get(line.getInvoice().getId());
            if (invoice.getStatus() != InvoiceStatus.ISSUED) {
                throw new ConflictException(
                        BillingErrors.INVOICE_NOT_PAYABLE,
                        "Invoice " + invoice.getInvoiceNumber() + " is not ISSUED");
            }
            BigDecimal remaining = line.getRemainingAmount();
            if (cmd.amount().compareTo(remaining) > 0) {
                throw new ConflictException(
                        BillingErrors.PAYMENT_EXCEEDS_REMAINING_DEBT,
                        "Allocated amount exceeds remaining balance on invoice line " + line.getId());
            }
            line.applyPayment(cmd.amount());
            results.add(new FeeReceiptAllocation(
                    invoice.getId(),
                    invoice.getInvoiceNumber(),
                    line.getId(),
                    invoice.getBilledPersonId(),
                    invoice.getUnitId(),
                    invoice.getUnitCodeSnapshot(),
                    YearMonth.from(invoice.getBillingMonth()),
                    line.getDescriptionSnapshot(),
                    cmd.amount(),
                    line.getRemainingAmount()));
        }
        invoiceLines.saveAllAndFlush(lockedLines.values());
        return results;
    }

    /**
     * Contract nội bộ cho module {@code collection} hoàn đảo {@code paid_amount} khi VOID payment.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reverseFeeReceipts(List<FeeAllocationCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            return;
        }
        Map<Long, BigDecimal> reversalByLineId = validateAndMapCommands(commands);

        List<InvoiceLineRepository.LineInvoiceId> lineInvoiceIds =
                invoiceLines.findInvoiceIdsByLineIdIn(reversalByLineId.keySet());
        if (lineInvoiceIds.size() != reversalByLineId.size()) {
            throw new ResourceNotFoundException("InvoiceLine", "ids", reversalByLineId.keySet());
        }

        Set<Long> sortedInvoiceIds = new TreeSet<>();
        for (InvoiceLineRepository.LineInvoiceId ids : lineInvoiceIds) {
            sortedInvoiceIds.add(ids.getInvoiceId());
        }
        invoices.lockAllByIdInOrderByIdAsc(sortedInvoiceIds);

        Set<Long> sortedLineIds = new TreeSet<>(reversalByLineId.keySet());
        Map<Long, InvoiceLineEntity> lockedLines =
                invoiceLines.lockAllByIdInOrderByIdAsc(sortedLineIds).stream()
                        .collect(Collectors.toMap(InvoiceLineEntity::getId, Function.identity()));

        for (Map.Entry<Long, BigDecimal> entry : reversalByLineId.entrySet()) {
            InvoiceLineEntity line = lockedLines.get(entry.getKey());
            if (line == null) {
                throw new ResourceNotFoundException("InvoiceLine", "id", entry.getKey());
            }
            if (entry.getValue().compareTo(line.getPaidAmount()) > 0) {
                throw new ConflictException(
                        BillingErrors.PAYMENT_REVERSAL_EXCEEDS_PAID,
                        "Cannot reverse more than currently paid amount on invoice line " + line.getId());
            }
            line.reversePayment(entry.getValue());
        }
        invoiceLines.saveAllAndFlush(lockedLines.values());
    }

    private long requireAccountantActorId() {
        return billingActorAccess.requireAccountantAccountId();
    }

    private static Map<Long, BigDecimal> validateAndMapCommands(List<FeeAllocationCommand> commands) {
        Map<Long, BigDecimal> map = new LinkedHashMap<>();
        for (FeeAllocationCommand cmd : commands) {
            if (cmd == null || cmd.invoiceLineId() <= 0 || cmd.amount() == null
                    || cmd.amount().compareTo(BigDecimal.ZERO) <= 0
                    || cmd.amount().stripTrailingZeros().scale() > 0) {
                throw new BusinessException(
                        BillingErrors.INVALID_ALLOCATION_AMOUNT,
                        "Each fee allocation must have positive whole-VND amount");
            }
            if (map.put(cmd.invoiceLineId(), cmd.amount().setScale(0, RoundingMode.UNNECESSARY)) != null) {
                throw new BusinessException(
                        BillingErrors.DUPLICATE_INVOICE_LINE_ALLOCATION,
                        "Duplicate invoiceLineId in the same payment: " + cmd.invoiceLineId());
            }
        }
        return map;
    }

    private List<InvoiceLineEntity> buildLinesFromInputs(
            List<InvoiceLineInput> inputs,
            BillingRecipient recipient,
            LocalDate monthStart) {
        if (inputs == null || inputs.isEmpty()) {
            throw new BusinessException(
                    BillingErrors.INVOICE_EMPTY_LINES,
                    "Invoice must contain at least one line");
        }

        Set<Long> requestedFeeTypeIds = new HashSet<>();
        for (InvoiceLineInput input : inputs) {
            if (!requestedFeeTypeIds.add(input.feeTypeId())) {
                throw new BusinessException(
                        BillingErrors.DUPLICATE_FEE_TYPE_IN_INVOICE,
                        "Duplicate feeTypeId in invoice: " + input.feeTypeId());
            }
        }

        Map<Long, FeeTypeEntity> feeTypeById = feeTypes.findAllByIdIn(requestedFeeTypeIds).stream()
                .collect(Collectors.toMap(FeeTypeEntity::getId, Function.identity()));
        if (feeTypeById.size() != requestedFeeTypeIds.size()) {
            throw new ResourceNotFoundException("FeeType", "ids", requestedFeeTypeIds);
        }

        Map<FeeRateKey, FeeRateEntity> effectiveRates =
                feeRates.findAllEffectiveRatesForTypesOnDate(requestedFeeTypeIds, monthStart).stream()
                        .collect(Collectors.toMap(
                                r -> new FeeRateKey(r.getFeeTypeId(), r.getUnitType()),
                                Function.identity()));

        List<InvoiceLineEntity> lines = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            InvoiceLineInput input = inputs.get(i);
            FeeTypeEntity feeType = feeTypeById.get(input.feeTypeId());
            if (!feeType.isActive()) {
                throw new ConflictException(
                        BillingErrors.FEE_TYPE_NOT_ACTIVE,
                        "Fee type " + feeType.getFeeCode() + " is not active");
            }

            String description = (input.description() != null && !input.description().isBlank())
                    ? input.description().trim()
                    : feeType.getFeeName();

            CalculationMethod method = feeType.getCalculationMethod();
            BigDecimal quantity;
            BigDecimal unitPrice;
            Long feeRateId;

            if (method == CalculationMethod.EXTERNAL_AMOUNT) {
                if (input.externalAmount() == null
                        || input.externalAmount().compareTo(BigDecimal.ZERO) <= 0
                        || input.quantity() != null) {
                    throw new BusinessException(
                            BillingErrors.INVOICE_LINE_INVALID_INPUT,
                            "EXTERNAL_AMOUNT line requires externalAmount > 0 and no quantity");
                }
                if (input.externalAmount().stripTrailingZeros().scale() > 0) {
                    throw new BusinessException(
                            BillingErrors.EXTERNAL_AMOUNT_WHOLE_VND_REQUIRED,
                            "externalAmount must be an integer VND amount");
                }
                quantity = BigDecimal.ONE;
                unitPrice = input.externalAmount().setScale(4, RoundingMode.UNNECESSARY);
                feeRateId = null;
            } else {
                if (input.externalAmount() != null) {
                    throw new BusinessException(
                            BillingErrors.INVOICE_LINE_INVALID_INPUT,
                            "externalAmount is only allowed for EXTERNAL_AMOUNT fee types");
                }
                FeeRateEntity rate = effectiveRates.get(
                        new FeeRateKey(feeType.getId(), recipient.unitType()));
                if (rate == null) {
                    // L-09: Không suy đoán đơn giá của loại căn khác nếu thiếu đơn giá cho unitType này
                    throw new ConflictException(
                            BillingErrors.FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE,
                            "No effective rate for feeType " + feeType.getFeeCode()
                                    + " and unitType " + recipient.unitType() + " on " + monthStart);
                }
                feeRateId = rate.getId();
                unitPrice = rate.getUnitPrice();

                if (method == CalculationMethod.AREA_RATE) {
                    if (input.quantity() != null) {
                        throw new BusinessException(
                                BillingErrors.INVOICE_LINE_INVALID_INPUT,
                                "AREA_RATE line derives quantity automatically from unit billableAreaM2");
                    }
                    quantity = recipient.billableAreaM2();
                } else if (method == CalculationMethod.FIXED) {
                    if (input.quantity() != null && input.quantity().compareTo(BigDecimal.ONE) != 0) {
                        throw new BusinessException(
                                BillingErrors.INVOICE_LINE_INVALID_INPUT,
                                "FIXED line quantity must be omitted or 1");
                    }
                    quantity = BigDecimal.ONE;
                } else {
                    if (input.quantity() == null || input.quantity().compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BusinessException(
                                BillingErrors.INVOICE_LINE_INVALID_INPUT,
                                "QUANTITY_RATE line requires quantity > 0");
                    }
                    quantity = input.quantity();
                }
            }

            lines.add(new InvoiceLineEntity(
                    i + 1,
                    feeType.getId(),
                    feeRateId,
                    description,
                    method,
                    feeType.getUnitOfMeasure(),
                    quantity,
                    unitPrice));
        }
        return lines;
    }

    private InvoiceEntity saveInvoiceWithUniqueGuard(InvoiceEntity invoice) {
        try {
            return invoices.saveAndFlush(invoice);
        } catch (DataIntegrityViolationException ex) {
            if (containsConstraint(ex, "uq_invoice_replacement")) {
                throw new ConflictException(
                        BillingErrors.INVOICE_ALREADY_REPLACED,
                        "This invoice has already been replaced");
            }
            if (containsConstraint(ex, "uq_invoice_active_month")
                    || containsConstraint(ex, "uq_invoice_revision")
                    || containsConstraint(ex, "uq_invoice_number")) {
                throw new ConflictException(
                        BillingErrors.INVOICE_ALREADY_EXISTS_FOR_MONTH,
                        "An invoice conflict occurred for this unit and billingMonth");
            }
            log.warn("Integrity constraint violation when saving invoice", ex);
            throw new ConflictException(
                    BillingErrors.BILLING_CONSTRAINT,
                    "Invoice violates system integrity constraints");
        }
    }

    private static void validateDueDate(LocalDate monthStart, LocalDate dueDate) {
        if (dueDate == null || dueDate.isBefore(monthStart)) {
            throw new BusinessException(
                    BillingErrors.INVALID_DUE_DATE,
                    "dueDate must be on or after the 1st day of billingMonth");
        }
    }

    private static String buildInvoiceNumber(
            YearMonth billingMonth, String unitCode, int revisionNumber) {
        // [NEED-TEAM-AGREEMENT: M5] Định dạng mã hóa đơn: INV-YYYYMM-UNITCODE-R{rev}
        String raw = "INV-" + billingMonth.format(MONTH_NUMBER_FORMAT)
                + "-" + unitCode + "-R" + revisionNumber;
        if (raw.length() > 64) {
            throw new IllegalStateException("Generated invoiceNumber exceeds 64 characters");
        }
        return raw;
    }

    private static boolean containsConstraint(Throwable error, String constraintName) {
        String needle = constraintName.toLowerCase(Locale.ROOT);
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && violation.getConstraintName() != null
                    && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
            if (cause instanceof SQLException sql
                    && sql.getErrorCode() == 1062
                    && sql.getMessage() != null
                    && sql.getMessage().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private void publishIssuedNotificationIfIssued(InvoiceEntity invoice) {
        if (invoice.getStatus() != InvoiceStatus.ISSUED) {
            return;
        }
        eventPublisher.publishEvent(new InvoiceIssuedNotificationEvent(
                invoice.getId(),
                invoice.getInvoiceNumber(),
                invoice.getUnitCodeSnapshot(),
                YearMonth.from(invoice.getBillingMonth()),
                invoice.getDueDate(),
                invoice.getBilledPersonId(),
                invoice.getTotalAmount()));
        if (invoice.getId() == null) {
            return;
        }
        List<BillableFeeLineSnapshot> unpaidSnapshots = invoice.getLines().stream()
                .filter(l -> l.getId() != null
                        && l.getRemainingAmount().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator.comparingInt(InvoiceLineEntity::getLineNumber))
                .map(l -> new BillableFeeLineSnapshot(
                        invoice.getId(),
                        invoice.getInvoiceNumber(),
                        l.getId(),
                        invoice.getBilledPersonId(),
                        l.getDescriptionSnapshot(),
                        l.getRemainingAmount()))
                .toList();
        if (!unpaidSnapshots.isEmpty()) {
            eventPublisher.publishEvent(new InvoiceIssuedEvent(
                    invoice.getId(),
                    invoice.getInvoiceNumber(),
                    invoice.getBilledPersonId(),
                    invoice.getBilledPersonNameSnapshot(),
                    invoice.getIssuedByAccountId(),
                    unpaidSnapshots));
        }
    }

    private InvoiceResponse toInvoiceResponse(InvoiceEntity e) {
        List<InvoiceLineResponse> lineResponses = e.getLines().stream()
                .map(l -> new InvoiceLineResponse(
                        l.getId(),
                        l.getLineNumber(),
                        l.getFeeTypeId(),
                        l.getFeeRateId(),
                        l.getDescriptionSnapshot(),
                        l.getCalculationMethodSnapshot(),
                        l.getUnitOfMeasureSnapshot(),
                        l.getQuantity(),
                        l.getUnitPrice(),
                        l.getAmount(),
                        l.getPaidAmount(),
                        l.getRemainingAmount()))
                .toList();

        return new InvoiceResponse(
                e.getId(),
                e.getInvoiceNumber(),
                e.getUnitId(),
                YearMonth.from(e.getBillingMonth()),
                e.getRevisionNumber(),
                e.getResponsibilityId(),
                e.getBilledPersonId(),
                e.getBilledPersonNameSnapshot(),
                e.getUnitCodeSnapshot(),
                e.getUnitTypeSnapshot(),
                e.getBillableAreaM2Snapshot(),
                e.getDueDate(),
                e.getStatus(),
                e.getPaymentStatus(),
                e.getTotalAmount(),
                e.getTotalPaidAmount(),
                e.getRemainingAmount(),
                e.getReplacesInvoiceId(),
                e.getCreatedByAccountId(),
                e.getCreatedAt(),
                e.getIssuedByAccountId(),
                e.getIssuedAt(),
                e.getCancelledByAccountId(),
                e.getCancelledAt(),
                e.getCancellationReason(),
                e.getVersion(),
                lineResponses);
    }

    private InvoiceSummaryResponse toInvoiceSummary(InvoiceEntity e) {
        return new InvoiceSummaryResponse(
                e.getId(),
                e.getInvoiceNumber(),
                e.getUnitId(),
                YearMonth.from(e.getBillingMonth()),
                e.getRevisionNumber(),
                e.getBilledPersonId(),
                e.getBilledPersonNameSnapshot(),
                e.getUnitCodeSnapshot(),
                e.getUnitTypeSnapshot(),
                e.getDueDate(),
                e.getStatus(),
                e.getPaymentStatus(),
                e.getTotalAmount(),
                e.getTotalPaidAmount(),
                e.getRemainingAmount(),
                e.getIssuedAt(),
                e.getVersion());
    }

    private record FeeRateKey(Long feeTypeId, UnitType unitType) {}
}

package com.project.bluemoon.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.project.bluemoon.billing.api.FeeAllocationCommand;
import com.project.bluemoon.billing.api.FeeReceiptAllocation;
import com.project.bluemoon.billing.dto.request.CancelInvoiceRequest;
import com.project.bluemoon.billing.dto.request.CreateInvoiceRequest;
import com.project.bluemoon.billing.dto.request.GenerateMonthlyInvoicesRequest;
import com.project.bluemoon.billing.dto.request.InvoiceLineInput;
import com.project.bluemoon.billing.dto.request.ReplaceInvoiceRequest;
import com.project.bluemoon.billing.dto.request.UpdateInvoiceRequest;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.dto.response.MonthlyInvoiceGenerationResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.FeeRateEntity;
import com.project.bluemoon.billing.entity.FeeTypeEntity;
import com.project.bluemoon.billing.entity.InvoiceEntity;
import com.project.bluemoon.billing.entity.InvoiceLineEntity;
import com.project.bluemoon.billing.entity.InvoicePaymentStatus;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.billing.repository.FeeRateRepository;
import com.project.bluemoon.billing.repository.FeeTypeRepository;
import com.project.bluemoon.billing.repository.InvoiceLineRepository;
import com.project.bluemoon.billing.repository.InvoiceRepository;
import com.project.bluemoon.property.api.BillingRecipient;
import com.project.bluemoon.property.api.PropertyBillingLookup;
import com.project.bluemoon.property.api.ResponsibilityType;
import com.project.bluemoon.property.api.UnitStatus;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.ApplicationEventPublisher;

class InvoiceServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T08:00:00Z");
    private static final YearMonth DEC_2026 = YearMonth.of(2026, 12);
    private static final LocalDate DEC_01 = LocalDate.of(2026, 12, 1);

    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final InvoiceLineRepository invoiceLines = mock(InvoiceLineRepository.class);
    private final FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    private final FeeRateRepository feeRates = mock(FeeRateRepository.class);
    private final PropertyBillingLookup propertyBillingLookup = mock(PropertyBillingLookup.class);
    private final BillingPersonLookup billingPersonLookup = mock(BillingPersonLookup.class);
    private final BillingActorAccess billingActorAccess = mock(BillingActorAccess.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final InvoiceService service = new InvoiceService(
            invoices,
            invoiceLines,
            feeTypes,
            feeRates,
            propertyBillingLookup,
            billingPersonLookup,
            billingActorAccess,
            clock,
            eventPublisher, mock(com.project.bluemoon.residency.api.ParkingCardLookup.class));

    @Test
    void createDraftRoundsHalfUpUsesDayOneSnapshotAndForbidsRateFallback() {
        when(billingActorAccess.requireAccountantAccountId()).thenReturn(9L);

        BillingRecipient apartment = new BillingRecipient(
                1L, "A-101", UnitType.APARTMENT, new BigDecimal("75.55"),
                22L, 501L, ResponsibilityType.OWNER, 77L, LocalDate.of(2026, 1, 1), null);
        when(propertyBillingLookup.findBillingRecipientForMonthForShare(1L, DEC_2026))
                .thenReturn(Optional.of(apartment));
        when(invoices.existsByUnitIdAndBillingMonthAndStatusIn(any(), any(), any())).thenReturn(false);
        when(invoices.findTopByUnitIdAndBillingMonthOrderByRevisionNumberDesc(1L, DEC_01))
                .thenReturn(Optional.empty());
        when(billingPersonLookup.resolvePersonNameSnapshot(501L)).thenReturn("Nguyen Van A");

        FeeTypeEntity mgmt = feeType(10L, "MGMT", "Phí quản lý", CalculationMethod.AREA_RATE, true);
        FeeRateEntity aptRate = feeRate(30L, 10L, UnitType.APARTMENT, new BigDecimal("6505.0000"));
        when(feeTypes.findAllByIdIn(Set.of(10L))).thenReturn(List.of(mgmt));
        when(feeRates.findAllEffectiveRatesForTypesOnDate(Set.of(10L), DEC_01))
                .thenReturn(List.of(aptRate));
        stubSaveInvoiceWithGeneratedIds();

        // 75.55 * 6505 = 491452.75 -> làm tròn HALF_UP = 491453 (L-09)
        InvoiceResponse created = service.createDraft(new CreateInvoiceRequest(
                1L,
                DEC_2026,
                LocalDate.of(2026, 12, 15),
                List.of(new InvoiceLineInput(10L, null, null, null))));

        assertEquals("INV-202612-A-101-R1", created.invoiceNumber());
        assertEquals(InvoiceStatus.DRAFT, created.status());
        assertEquals("Nguyen Van A", created.billedPersonNameSnapshot());
        assertEquals(new BigDecimal("491453"), created.totalAmount());
        assertEquals(new BigDecimal("491453"), created.remainingAmount());

        // L-09: KIOSK thiếu rate thì báo 409 FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE, không dùng giá APARTMENT
        BillingRecipient kiosk = new BillingRecipient(
                2L, "K-01", UnitType.KIOSK, new BigDecimal("30.00"),
                23L, 502L, ResponsibilityType.BUILDING_TENANT, null, LocalDate.of(2026, 1, 1), null);
        when(propertyBillingLookup.findBillingRecipientForMonthForShare(2L, DEC_2026))
                .thenReturn(Optional.of(kiosk));
        when(invoices.findTopByUnitIdAndBillingMonthOrderByRevisionNumberDesc(2L, DEC_01))
                .thenReturn(Optional.empty());
        when(billingPersonLookup.resolvePersonNameSnapshot(502L)).thenReturn("Khach thue K01");

        ConflictException missingRate = assertThrows(
                ConflictException.class,
                () -> service.createDraft(new CreateInvoiceRequest(
                        2L,
                        DEC_2026,
                        LocalDate.of(2026, 12, 15),
                        List.of(new InvoiceLineInput(10L, null, null, null)))));
        assertEquals(BillingErrors.FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE, missingRate.getCode());
    }

    @Test
    void generateMonthlyBatchCreatesValidUnitsAndReportsSkippedUnits() {
        when(billingActorAccess.requireAccountantAccountId()).thenReturn(9L);

        FeeTypeEntity mgmt = feeType(10L, "MGMT", "Phí quản lý", CalculationMethod.AREA_RATE, true);
        FeeRateEntity aptRate = feeRate(30L, 10L, UnitType.APARTMENT, new BigDecimal("10000.0000"));
        when(feeTypes.findAllByMandatoryTrueAndActiveTrueOrderByIdAsc()).thenReturn(List.of(mgmt));
        when(feeRates.findAllEffectiveRatesForTypesOnDate(List.of(10L), DEC_01))
                .thenReturn(List.of(aptRate));

        UnitSummary u1 = new UnitSummary(1L, "A-101", UnitType.APARTMENT, new BigDecimal("70.00"), UnitStatus.ACTIVE);
        UnitSummary u2 = new UnitSummary(2L, "A-102", UnitType.APARTMENT, new BigDecimal("70.00"), UnitStatus.ACTIVE);
        UnitSummary u3 = new UnitSummary(3L, "A-103", UnitType.APARTMENT, new BigDecimal("70.00"), UnitStatus.ACTIVE);
        UnitSummary u4 = new UnitSummary(4L, "K-01", UnitType.KIOSK, new BigDecimal("25.00"), UnitStatus.ACTIVE);
        when(propertyBillingLookup.findAllActiveUnits()).thenReturn(List.of(u1, u2, u3, u4));

        when(invoices.findUnitIdsByBillingMonthAndStatusIn(DEC_01, List.of(InvoiceStatus.DRAFT, InvoiceStatus.ISSUED)))
                .thenReturn(List.of(1L));
        when(invoices.findUnitIdsByBillingMonthAndStatusIn(DEC_01, List.of(InvoiceStatus.CANCELLED)))
                .thenReturn(List.of());

        BillingRecipient r2 = new BillingRecipient(
                2L, "A-102", UnitType.APARTMENT, new BigDecimal("70.00"),
                20L, 501L, ResponsibilityType.OWNER, 70L, DEC_01, null);
        BillingRecipient r4 = new BillingRecipient(
                4L, "K-01", UnitType.KIOSK, new BigDecimal("25.00"),
                40L, 502L, ResponsibilityType.BUILDING_TENANT, null, DEC_01, null);
        when(propertyBillingLookup.findBillingRecipientsForMonth(List.of(2L, 3L, 4L), DEC_2026))
                .thenReturn(Map.of(2L, r2, 4L, r4));
        when(billingPersonLookup.resolvePersonNameSnapshots(Set.of(501L, 502L)))
                .thenReturn(Map.of(501L, "Chu A102", 502L, "Thue K01"));
        when(propertyBillingLookup.findBillingRecipientForMonthForShare(2L, DEC_2026))
                .thenReturn(Optional.of(r2));
        when(propertyBillingLookup.findBillingRecipientForMonthForShare(4L, DEC_2026))
                .thenReturn(Optional.of(r4));
        stubSaveInvoiceWithGeneratedIds();

        MonthlyInvoiceGenerationResponse result = service.generateMonthlyBatch(
                new GenerateMonthlyInvoicesRequest(DEC_2026, LocalDate.of(2026, 12, 20), true));

        assertEquals(4, result.totalActiveUnits());
        assertEquals(1, result.createdCount());
        assertEquals(3, result.skippedCount());
        assertEquals(InvoiceStatus.ISSUED, result.createdInvoices().getFirst().status());
        assertEquals(new BigDecimal("700000"), result.createdInvoices().getFirst().totalAmount());
        assertEquals("SKIPPED_ALREADY_EXISTS", result.skippedUnits().get(0).reasonCode());
        assertEquals("SKIPPED_MISSING_RESPONSIBILITY", result.skippedUnits().get(1).reasonCode());
        assertEquals("SKIPPED_MISSING_FEE_RATE", result.skippedUnits().get(2).reasonCode());
    }

    @Test
    void cancelAndReplaceEnforcePaymentGuardAndIncrementRevision() {
        when(billingActorAccess.requireAccountantAccountId()).thenReturn(9L);

        InvoiceEntity paidIssued = issuedInvoice(50L, 1L, 501L, 1, new BigDecimal("200000"));
        paidIssued.getLines().getFirst().applyPayment(new BigDecimal("50000"));
        when(invoices.lockById(50L)).thenReturn(Optional.of(paidIssued));

        ConflictException blockedCancel = assertThrows(
                ConflictException.class,
                () -> service.cancel(50L, new CancelInvoiceRequest("Sai số")));
        assertEquals(BillingErrors.INVOICE_HAS_PAYMENTS, blockedCancel.getCode());

        InvoiceEntity unpaidIssued = issuedInvoice(51L, 1L, 501L, 1, new BigDecimal("200000"));
        when(invoices.lockById(51L)).thenReturn(Optional.of(unpaidIssued));
        when(invoices.saveAndFlush(any(InvoiceEntity.class))).thenAnswer(inv -> {
            InvoiceEntity e = inv.getArgument(0);
            if (e.getId() == null) {
                ReflectionTestUtils.setField(e, "id", 52L);
            }
            return e;
        });

        BillingRecipient recipient = new BillingRecipient(
                1L, "A-101", UnitType.APARTMENT, new BigDecimal("70.00"),
                20L, 501L, ResponsibilityType.OWNER, 70L, DEC_01, null);
        when(propertyBillingLookup.findBillingRecipientForMonthForShare(1L, DEC_2026))
                .thenReturn(Optional.of(recipient));
        when(billingPersonLookup.resolvePersonNameSnapshot(501L)).thenReturn("Nguyen Van A");

        FeeTypeEntity fixed = feeType(11L, "CLEAN", "Vệ sinh", CalculationMethod.FIXED, true);
        FeeRateEntity fixedRate = feeRate(31L, 11L, UnitType.APARTMENT, new BigDecimal("150000.0000"));
        when(feeTypes.findAllByIdIn(Set.of(11L))).thenReturn(List.of(fixed));
        when(feeRates.findAllEffectiveRatesForTypesOnDate(Set.of(11L), DEC_01))
                .thenReturn(List.of(fixedRate));

        InvoiceResponse replaced = service.replace(51L, new ReplaceInvoiceRequest(
                "Điều chỉnh phí",
                LocalDate.of(2026, 12, 25),
                List.of(new InvoiceLineInput(11L, null, null, null)),
                true));

        assertEquals(InvoiceStatus.CANCELLED, unpaidIssued.getStatus());
        assertEquals(52L, replaced.id());
        assertEquals(2, replaced.revisionNumber());
        assertEquals(51L, replaced.replacesInvoiceId());
        assertEquals("INV-202612-A-101-R2", replaced.invoiceNumber());
        assertEquals(InvoiceStatus.ISSUED, replaced.status());
    }

    @Test
    void updateDraftRejectsIssuedInvoiceAndStaleVersion() {
        when(billingActorAccess.requireAccountantAccountId()).thenReturn(9L);

        InvoiceEntity draft = draftInvoice(60L, 1L, 501L, 1L);
        when(invoices.lockById(60L)).thenReturn(Optional.of(draft));
        ConflictException stale = assertThrows(
                ConflictException.class,
                () -> service.updateDraft(60L, new UpdateInvoiceRequest(
                        LocalDate.of(2026, 12, 20),
                        List.of(new InvoiceLineInput(10L, null, null, null)),
                        0L)));
        assertEquals(BillingErrors.INVOICE_VERSION_CONFLICT, stale.getCode());

        InvoiceEntity issued = issuedInvoice(61L, 1L, 501L, 1, new BigDecimal("100000"));
        ReflectionTestUtils.setField(issued, "version", 0L);
        when(invoices.lockById(61L)).thenReturn(Optional.of(issued));
        ConflictException notDraft = assertThrows(
                ConflictException.class,
                () -> service.updateDraft(61L, new UpdateInvoiceRequest(
                        LocalDate.of(2026, 12, 20),
                        List.of(new InvoiceLineInput(10L, null, null, null)),
                        0L)));
        assertEquals(BillingErrors.INVOICE_NOT_DRAFT, notDraft.getCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void userViewerEnforcesL07OwnIssuedInvoicesOnly() {
        when(billingActorAccess.requireInvoiceViewer())
                .thenReturn(new BillingActorAccess.BillingActor(88L, 501L, false));

        InvoiceEntity ownIssued = issuedInvoice(70L, 1L, 501L, 1, new BigDecimal("100000"));
        InvoiceEntity otherIssued = issuedInvoice(71L, 2L, 602L, 1, new BigDecimal("100000"));
        InvoiceEntity ownDraft = draftInvoice(72L, 1L, 501L, 0L);

        when(invoices.findDetailedById(70L)).thenReturn(Optional.of(ownIssued));
        when(invoices.findDetailedById(71L)).thenReturn(Optional.of(otherIssued));
        when(invoices.findDetailedById(72L)).thenReturn(Optional.of(ownDraft));

        assertEquals(70L, service.get(70L).id());
        assertThrows(AccessDeniedException.class, () -> service.get(71L));
        assertThrows(AccessDeniedException.class, () -> service.get(72L));
        assertThrows(AccessDeniedException.class,
                () -> service.search(null, 602L, DEC_2026, null, null, 0, 20));

        when(invoices.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ownIssued)));
        when(invoices.findAllWithLinesByIdIn(List.of(70L))).thenReturn(List.of(ownIssued));

        PageResponse<InvoiceSummaryResponse> page =
                service.search(null, null, DEC_2026, null, null, 0, 20);
        assertEquals(1, page.totalElements());
        assertEquals(501L, page.items().getFirst().billedPersonId());
    }

    @Test
    void allocateAndReverseFeeReceiptsEnforceBalanceAndStatus() {
        InvoiceEntity issued = issuedInvoice(80L, 1L, 501L, 1, new BigDecimal("500000"));
        InvoiceLineEntity line = issued.getLines().getFirst();
        ReflectionTestUtils.setField(line, "id", 801L);

        InvoiceLineRepository.LineInvoiceId ids = mock(InvoiceLineRepository.LineInvoiceId.class);
        when(ids.getInvoiceId()).thenReturn(80L);
        when(invoiceLines.findInvoiceIdsByLineIdIn(Set.of(801L))).thenReturn(List.of(ids));
        when(invoices.lockAllByIdInOrderByIdAsc(Set.of(80L))).thenReturn(List.of(issued));
        when(invoiceLines.lockAllByIdInOrderByIdAsc(Set.of(801L))).thenReturn(List.of(line));

        List<FeeReceiptAllocation> firstAlloc = service.allocateFeeReceipts(
                List.of(new FeeAllocationCommand(801L, new BigDecimal("200000"))));
        assertEquals(new BigDecimal("300000"), firstAlloc.getFirst().remainingAfterAllocation());
        assertEquals(InvoicePaymentStatus.PARTIALLY_PAID, issued.getPaymentStatus());

        ConflictException overpay = assertThrows(
                ConflictException.class,
                () -> service.allocateFeeReceipts(
                        List.of(new FeeAllocationCommand(801L, new BigDecimal("350000")))));
        assertEquals(BillingErrors.PAYMENT_EXCEEDS_REMAINING_DEBT, overpay.getCode());

        ConflictException overReverse = assertThrows(
                ConflictException.class,
                () -> service.reverseFeeReceipts(
                        List.of(new FeeAllocationCommand(801L, new BigDecimal("250000")))));
        assertEquals(BillingErrors.PAYMENT_REVERSAL_EXCEEDS_PAID, overReverse.getCode());

        service.reverseFeeReceipts(List.of(new FeeAllocationCommand(801L, new BigDecimal("200000"))));
        assertEquals(BigDecimal.ZERO, line.getPaidAmount());
        assertEquals(InvoicePaymentStatus.UNPAID, issued.getPaymentStatus());
    }

    private void stubSaveInvoiceWithGeneratedIds() {
        AtomicLong invoiceSeq = new AtomicLong(100L);
        AtomicLong lineSeq = new AtomicLong(1000L);
        when(invoices.saveAndFlush(any(InvoiceEntity.class))).thenAnswer(inv -> {
            InvoiceEntity e = inv.getArgument(0);
            if (e.getId() == null) {
                ReflectionTestUtils.setField(e, "id", invoiceSeq.getAndIncrement());
                ReflectionTestUtils.setField(e, "version", 0L);
            }
            for (InvoiceLineEntity line : e.getLines()) {
                if (line.getId() == null) {
                    ReflectionTestUtils.setField(line, "id", lineSeq.getAndIncrement());
                }
            }
            return e;
        });
    }

    private static FeeTypeEntity feeType(
            long id, String code, String name, CalculationMethod method, boolean mandatory) {
        FeeTypeEntity ft = new FeeTypeEntity(code, name, method, "m2", mandatory, true, 1L, NOW);
        ReflectionTestUtils.setField(ft, "id", id);
        ReflectionTestUtils.setField(ft, "version", 0L);
        return ft;
    }

    private static FeeRateEntity feeRate(long id, long feeTypeId, UnitType unitType, BigDecimal price) {
        FeeRateEntity r = new FeeRateEntity(
                feeTypeId, unitType, price, LocalDate.of(2026, 1, 1), null, 1L, NOW);
        ReflectionTestUtils.setField(r, "id", id);
        return r;
    }

    private static InvoiceEntity draftInvoice(long id, long unitId, long billedPersonId, long version) {
        InvoiceEntity e = new InvoiceEntity(
                "INV-202612-A-101-R1",
                unitId,
                DEC_01,
                1,
                20L,
                billedPersonId,
                "Nguyen Van A",
                "A-101",
                UnitType.APARTMENT,
                new BigDecimal("70.00"),
                LocalDate.of(2026, 12, 15),
                null,
                9L,
                NOW);
        ReflectionTestUtils.setField(e, "id", id);
        ReflectionTestUtils.setField(e, "version", version);
        e.addLine(new InvoiceLineEntity(
                1, 10L, 30L, "Phí quản lý", CalculationMethod.FIXED, "căn",
                BigDecimal.ONE, new BigDecimal("100000")));
        return e;
    }

    private static InvoiceEntity issuedInvoice(
            long id, long unitId, long billedPersonId, int rev, BigDecimal amount) {
        InvoiceEntity e = new InvoiceEntity(
                "INV-202612-A-101-R" + rev,
                unitId,
                DEC_01,
                rev,
                20L,
                billedPersonId,
                "Nguyen Van A",
                "A-101",
                UnitType.APARTMENT,
                new BigDecimal("70.00"),
                LocalDate.of(2026, 12, 15),
                rev > 1 ? id - 1 : null,
                9L,
                NOW);
        ReflectionTestUtils.setField(e, "id", id);
        ReflectionTestUtils.setField(e, "version", 1L);
        e.addLine(new InvoiceLineEntity(
                1, 10L, 30L, "Phí dịch vụ", CalculationMethod.FIXED, "căn", BigDecimal.ONE, amount));
        e.issue(9L, NOW);
        return e;
    }
}

package com.project.bluemoon.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.billing.dto.request.CloseFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeTypeRequest;
import com.project.bluemoon.billing.dto.request.UpdateFeeTypeRequest;
import com.project.bluemoon.billing.dto.response.FeeRateResponse;
import com.project.bluemoon.billing.dto.response.FeeTypeResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.FeeRateEntity;
import com.project.bluemoon.billing.entity.FeeTypeEntity;
import com.project.bluemoon.billing.repository.FeeRateRepository;
import com.project.bluemoon.billing.repository.FeeTypeRepository;
import com.project.bluemoon.billing.repository.InvoiceLineRepository;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FeePolicyServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-15T00:00:00Z");

    private final FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    private final FeeRateRepository feeRates = mock(FeeRateRepository.class);
    private final InvoiceLineRepository invoiceLines = mock(InvoiceLineRepository.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final FeePolicyService service = new FeePolicyService(
            feeTypes, feeRates, invoiceLines, currentAccount, clock);

    @Test
    void createFeeTypeNormalizesCodeAndRejectsInvalidOrDuplicate() {
        when(currentAccount.requireActiveManager()).thenReturn(1L);
        when(feeTypes.existsByFeeCode("MGMT_FEE")).thenReturn(false);
        when(feeTypes.saveAndFlush(any(FeeTypeEntity.class))).thenAnswer(inv -> {
            FeeTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", 10L);
            ReflectionTestUtils.setField(e, "version", 0L);
            return e;
        });

        FeeTypeResponse created = service.createFeeType(new CreateFeeTypeRequest(
                "  mgmt_fee ",
                "Phí quản lý",
                CalculationMethod.AREA_RATE,
                "m2",
                true,
                true));

        assertEquals(10L, created.id());
        assertEquals("MGMT_FEE", created.feeCode());
        assertEquals(CalculationMethod.AREA_RATE, created.calculationMethod());

        BusinessException invalid = assertThrows(
                BusinessException.class,
                () -> service.createFeeType(new CreateFeeTypeRequest(
                        "bad code!",
                        "Invalid",
                        CalculationMethod.FIXED,
                        "căn",
                        false,
                        true)));
        assertEquals(BillingErrors.FEE_CODE_INVALID, invalid.getCode());

        when(feeTypes.existsByFeeCode("MGMT_FEE")).thenReturn(true);
        ConflictException dup = assertThrows(
                ConflictException.class,
                () -> service.createFeeType(new CreateFeeTypeRequest(
                        "mgmt_fee",
                        "Duplicate",
                        CalculationMethod.AREA_RATE,
                        "m2",
                        true,
                        true)));
        assertEquals(BillingErrors.FEE_CODE_EXISTS, dup.getCode());
    }

    @Test
    void updateFeeTypeChecksVersionAndBlocksMethodChangeWhenInUse() {
        when(currentAccount.requireActiveManager()).thenReturn(1L);
        FeeTypeEntity existing = new FeeTypeEntity(
                "MGMT_FEE", "Phí quản lý", CalculationMethod.AREA_RATE, "m2", true, true, 1L, NOW);
        ReflectionTestUtils.setField(existing, "id", 10L);
        ReflectionTestUtils.setField(existing, "version", 2L);
        when(feeTypes.lockById(10L)).thenReturn(Optional.of(existing));

        ConflictException stale = assertThrows(
                ConflictException.class,
                () -> service.updateFeeType(10L, new UpdateFeeTypeRequest(
                        "Mới", CalculationMethod.AREA_RATE, "m2", true, true, 1L)));
        assertEquals(BillingErrors.FEE_TYPE_VERSION_CONFLICT, stale.getCode());

        when(feeRates.existsByFeeTypeId(10L)).thenReturn(true);
        ConflictException methodLocked = assertThrows(
                ConflictException.class,
                () -> service.updateFeeType(10L, new UpdateFeeTypeRequest(
                        "Mới", CalculationMethod.FIXED, "căn", true, true, 2L)));
        assertEquals(BillingErrors.FEE_TYPE_IN_USE, methodLocked.getCode());

        when(feeTypes.saveAndFlush(existing)).thenReturn(existing);
        FeeTypeResponse updated = service.updateFeeType(10L, new UpdateFeeTypeRequest(
                "Phí quản lý chung cư", CalculationMethod.AREA_RATE, "m2", false, true, 2L));
        assertEquals("Phí quản lý chung cư", updated.feeName());
        assertEquals(false, updated.mandatory());
    }

    @Test
    void createFeeRateAllowsFutureValidFromAndRejectsExternalOrOverlap() {
        when(currentAccount.requireActiveManager()).thenReturn(1L);
        FeeTypeEntity areaType = new FeeTypeEntity(
                "MGMT_FEE", "Phí quản lý", CalculationMethod.AREA_RATE, "m2", true, true, 1L, NOW);
        ReflectionTestUtils.setField(areaType, "id", 10L);
        when(feeTypes.lockById(10L)).thenReturn(Optional.of(areaType));

        LocalDate futureStart = LocalDate.of(2027, 1, 1);
        when(feeRates.existsOverlapping(10L, UnitType.APARTMENT, futureStart, null)).thenReturn(false);
        when(feeRates.saveAndFlush(any(FeeRateEntity.class))).thenAnswer(inv -> {
            FeeRateEntity r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", 31L);
            return r;
        });

        FeeRateResponse saved = service.createFeeRate(10L, new CreateFeeRateRequest(
                UnitType.APARTMENT, new BigDecimal("12000.0000"), futureStart, null));
        assertEquals(31L, saved.id());
        assertEquals(futureStart, saved.validFrom());

        when(feeRates.existsOverlapping(10L, UnitType.APARTMENT, futureStart, null)).thenReturn(true);
        ConflictException overlap = assertThrows(
                ConflictException.class,
                () -> service.createFeeRate(10L, new CreateFeeRateRequest(
                        UnitType.APARTMENT, new BigDecimal("13000.0000"), futureStart, null)));
        assertEquals(BillingErrors.FEE_RATE_OVERLAP, overlap.getCode());

        BusinessException badRange = assertThrows(
                BusinessException.class,
                () -> service.createFeeRate(10L, new CreateFeeRateRequest(
                        UnitType.APARTMENT,
                        new BigDecimal("12000.0000"),
                        futureStart,
                        futureStart)));
        assertEquals(BillingErrors.INVALID_EFFECTIVE_PERIOD, badRange.getCode());

        FeeTypeEntity externalType = new FeeTypeEntity(
                "WATER", "Nước", CalculationMethod.EXTERNAL_AMOUNT, "đợt", false, true, 1L, NOW);
        ReflectionTestUtils.setField(externalType, "id", 20L);
        when(feeTypes.lockById(20L)).thenReturn(Optional.of(externalType));
        BusinessException mismatch = assertThrows(
                BusinessException.class,
                () -> service.createFeeRate(20L, new CreateFeeRateRequest(
                        UnitType.APARTMENT, new BigDecimal("1000"), futureStart, null)));
        assertEquals(BillingErrors.FEE_TYPE_METHOD_MISMATCH, mismatch.getCode());
    }

    @Test
    void closeFeeRateUpdatesEndDateAndValidatesBounds() {
        when(currentAccount.requireActiveManager()).thenReturn(2L);
        when(feeTypes.existsById(10L)).thenReturn(true);
        FeeRateEntity rate = new FeeRateEntity(
                10L, UnitType.KIOSK, new BigDecimal("15000.0000"),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 1), 1L, NOW);
        ReflectionTestUtils.setField(rate, "id", 55L);
        when(feeRates.lockByIdAndFeeTypeId(55L, 10L)).thenReturn(Optional.of(rate));
        when(feeRates.saveAndFlush(rate)).thenReturn(rate);

        BusinessException beforeStart = assertThrows(
                BusinessException.class,
                () -> service.closeFeeRate(10L, 55L, new CloseFeeRateRequest(LocalDate.of(2026, 1, 1))));
        assertEquals(BillingErrors.INVALID_EFFECTIVE_PERIOD, beforeStart.getCode());

        ConflictException afterClosed = assertThrows(
                ConflictException.class,
                () -> service.closeFeeRate(10L, 55L, new CloseFeeRateRequest(LocalDate.of(2026, 12, 1))));
        assertEquals(BillingErrors.FEE_RATE_ALREADY_CLOSED, afterClosed.getCode());

        FeeRateResponse closed = service.closeFeeRate(
                10L, 55L, new CloseFeeRateRequest(LocalDate.of(2026, 6, 1)));
        assertEquals(LocalDate.of(2026, 6, 1), closed.validTo());
        assertEquals(2L, closed.closedByAccountId());
        verify(feeRates).saveAndFlush(rate);
    }

    @Test
    void listFeeTypesRejectsInvalidPagination() {
        BusinessException badPage = assertThrows(
                BusinessException.class,
                () -> service.listFeeTypes(null, null, null, null, -1, 20));
        assertEquals(BillingErrors.INVALID_PAGE, badPage.getCode());
    }
}

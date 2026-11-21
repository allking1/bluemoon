package com.project.bluemoon.property.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.property.dto.request.AssignBillingResponsibilityRequest;
import com.project.bluemoon.property.dto.request.ClosePeriodRequest;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.property.dto.request.RecordOwnershipRequest;
import com.project.bluemoon.property.dto.request.TransferOwnershipRequest;
import com.project.bluemoon.property.entity.BillingResponsibilityEntity;
import com.project.bluemoon.property.entity.ResponsibilityType;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitOwnershipEntity;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class UnitOwnershipServiceTest {
    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitOwnershipRepository ownerships = mock(UnitOwnershipRepository.class);
    private final BillingResponsibilityRepository responsibilities =
            mock(BillingResponsibilityRepository.class);
    private final PersonDirectory personDirectory = mock(PersonDirectory.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final UnitOwnershipService service = new UnitOwnershipService(
            units, ownerships, responsibilities, personDirectory, currentAccount, clock);

    @BeforeEach
    void setUp() {
        when(currentAccount.requireActiveManager()).thenReturn(42L);
        when(currentAccount.requireActiveViewer()).thenReturn(42L);
    }

    @Test
    void draftUnitCannotRecordOwnership() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, NOW);
        ReflectionTestUtils.setField(draft, "id", 1L);
        when(units.lockById(1L)).thenReturn(Optional.of(draft));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> service.recordOwnership(
                        1L,
                        new RecordOwnershipRequest(
                                10L, new BigDecimal("100.00"), LocalDate.of(2026, 1, 1), null)));
        assertEquals(PropertyErrors.UNIT_NOT_ACTIVE, ex.getCode());
    }

    @Test
    void futureEffectiveDateAndInvalidPeriodAreRejected() {
        BusinessException futureDate = assertThrows(
                BusinessException.class,
                () -> service.recordOwnership(
                        1L,
                        new RecordOwnershipRequest(
                                10L, new BigDecimal("100.00"), LocalDate.of(2026, 11, 1), null)));
        assertEquals(PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, futureDate.getCode());

        BusinessException sameDatePeriod = assertThrows(
                BusinessException.class,
                () -> service.recordOwnership(
                        1L,
                        new RecordOwnershipRequest(
                                10L,
                                new BigDecimal("100.00"),
                                LocalDate.of(2026, 5, 1),
                                LocalDate.of(2026, 5, 1))));
        assertEquals(PropertyErrors.INVALID_EFFECTIVE_PERIOD, sameDatePeriod.getCode());
    }

    @Test
    void overlappingOwnershipAndShareSumExceedingHundredAreRejectedWhileNullShareIsAllowed() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));
        LocalDate start = LocalDate.of(2026, 1, 1);

        when(ownerships.existsOverlappingForSameOwner(1L, 10L, start, null)).thenReturn(true);
        ConflictException overlap = assertThrows(
                ConflictException.class,
                () -> service.recordOwnership(
                        1L, new RecordOwnershipRequest(10L, new BigDecimal("50.00"), start, null)));
        assertEquals(PropertyErrors.OWNERSHIP_OVERLAP, overlap.getCode());

        when(ownerships.existsOverlappingForSameOwner(1L, 20L, start, null)).thenReturn(false);
        UnitOwnershipEntity firstOwner = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("60.00"), start, null, 42L, NOW);
        when(ownerships.findOverlappingByUnitId(1L, start, null)).thenReturn(List.of(firstOwner));

        ConflictException shareExceeded = assertThrows(
                ConflictException.class,
                () -> service.recordOwnership(
                        1L, new RecordOwnershipRequest(20L, new BigDecimal("50.00"), start, null)));
        assertEquals(PropertyErrors.OWNERSHIP_SHARE_EXCEEDS_100, shareExceeded.getCode());

        when(ownerships.saveAndFlush(any(UnitOwnershipEntity.class)))
                .thenAnswer(inv -> {
                    UnitOwnershipEntity saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 102L);
                    return saved;
                });
        var coOwnerWithNullShare = service.recordOwnership(
                1L, new RecordOwnershipRequest(20L, null, start, null));
        assertEquals(20L, coOwnerWithNullShare.ownerPersonId());
        assertNull(coOwnerWithNullShare.sharePercentage());
    }

    @Test
    void shareTotalValidationEvaluatesEachTimelinePointSeparately() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        UnitOwnershipEntity periodA = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("50.00"),
                LocalDate.of(2020, 1, 1), LocalDate.of(2022, 1, 1), 42L, NOW);
        UnitOwnershipEntity periodB = new UnitOwnershipEntity(
                1L, 20L, new BigDecimal("50.00"),
                LocalDate.of(2023, 1, 1), null, 42L, NOW);
        when(ownerships.findOverlappingByUnitId(1L, LocalDate.of(2020, 1, 1), null))
                .thenReturn(List.of(periodA, periodB));
        when(ownerships.saveAndFlush(any(UnitOwnershipEntity.class)))
                .thenAnswer(inv -> {
                    UnitOwnershipEntity saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 300L);
                    return saved;
                });

        var result = service.recordOwnership(
                1L, new RecordOwnershipRequest(30L, new BigDecimal("50.00"), LocalDate.of(2020, 1, 1), null));
        assertEquals(new BigDecimal("50.00"), result.sharePercentage());

        // Kiểm tra mốc 2023-01-01 vượt 100% khi periodB = 60% dù tại validFrom 2020-01-01 chỉ có 50% + 50% = 100%
        UnitOwnershipEntity periodBLarger = new UnitOwnershipEntity(
                1L, 20L, new BigDecimal("60.00"),
                LocalDate.of(2023, 1, 1), null, 42L, NOW);
        when(ownerships.findOverlappingByUnitId(1L, LocalDate.of(2020, 1, 1), null))
                .thenReturn(List.of(periodA, periodBLarger));

        ConflictException laterPointExceeded = assertThrows(
                ConflictException.class,
                () -> service.recordOwnership(
                        1L, new RecordOwnershipRequest(30L, new BigDecimal("50.00"), LocalDate.of(2020, 1, 1), null)));
        assertEquals(PropertyErrors.OWNERSHIP_SHARE_EXCEEDS_100, laterPointExceeded.getCode());
    }

    @Test
    void buildingTenantRequiresEvidenceAndNoOverlappingOwner() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        BusinessException missingEvidence = assertThrows(
                BusinessException.class,
                () -> service.assignBillingResponsibility(
                        1L,
                        new AssignBillingResponsibilityRequest(
                                10L,
                                ResponsibilityType.BUILDING_TENANT,
                                null,
                                LocalDate.of(2026, 1, 1),
                                null,
                                "  ")));
        assertEquals(PropertyErrors.EVIDENCE_REQUIRED, missingEvidence.getCode());

        UnitOwnershipEntity existingOwner = new UnitOwnershipEntity(
                1L, 99L, null, LocalDate.of(2026, 1, 1), null, 42L, NOW);
        when(ownerships.findOverlappingByUnitId(1L, LocalDate.of(2026, 1, 1), null))
                .thenReturn(List.of(existingOwner));

        ConflictException soldUnitConflict = assertThrows(
                ConflictException.class,
                () -> service.assignBillingResponsibility(
                        1L,
                        new AssignBillingResponsibilityRequest(
                                10L,
                                ResponsibilityType.BUILDING_TENANT,
                                null,
                                LocalDate.of(2026, 1, 1),
                                null,
                                "HD-THUE-01")));
        assertEquals(PropertyErrors.UNIT_HAS_OWNER_IN_PERIOD, soldUnitConflict.getCode());
    }

    @Test
    void ownerBillingResponsibilityValidatesOwnershipMatchAndPeriod() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        UnitOwnershipEntity ownership = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"),
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 6, 1), 42L, NOW);
        ReflectionTestUtils.setField(ownership, "id", 100L);
        when(ownerships.findById(100L)).thenReturn(Optional.of(ownership));

        ConflictException outsidePeriod = assertThrows(
                ConflictException.class,
                () -> service.assignBillingResponsibility(
                        1L,
                        new AssignBillingResponsibilityRequest(
                                10L,
                                ResponsibilityType.OWNER,
                                100L,
                                LocalDate.of(2026, 1, 1),
                                LocalDate.of(2026, 6, 1),
                                null)));
        assertEquals(PropertyErrors.RESPONSIBILITY_OUTSIDE_OWNERSHIP, outsidePeriod.getCode());

        ConflictException wrongPerson = assertThrows(
                ConflictException.class,
                () -> service.assignBillingResponsibility(
                        1L,
                        new AssignBillingResponsibilityRequest(
                                99L,
                                ResponsibilityType.OWNER,
                                100L,
                                LocalDate.of(2026, 2, 1),
                                LocalDate.of(2026, 6, 1),
                                null)));
        assertEquals(PropertyErrors.OWNERSHIP_MISMATCH, wrongPerson.getCode());
    }

    @Test
    void transferClosesAndFlushesOldRecordsWithAuditBeforeSavingNewRecords() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        LocalDate initialStart = LocalDate.of(2026, 1, 1);
        LocalDate transferDate = LocalDate.of(2026, 6, 15);

        UnitOwnershipEntity oldOwner = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"), initialStart, null, 42L, NOW);
        ReflectionTestUtils.setField(oldOwner, "id", 100L);

        BillingResponsibilityEntity oldResp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.OWNER, 100L, initialStart, null, null, 42L, NOW);

        when(ownerships.findEffectiveByUnitIdOnDate(1L, transferDate)).thenReturn(List.of(oldOwner));
        when(ownerships.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(oldOwner));
        when(responsibilities.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(oldResp));
        when(responsibilities.findEffectiveByUnitIdOnDate(1L, transferDate))
                .thenReturn(Optional.of(oldResp));
        when(ownerships.saveAndFlush(any(UnitOwnershipEntity.class)))
                .thenAnswer(inv -> {
                    UnitOwnershipEntity saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 101L);
                    return saved;
                });

        var request = new TransferOwnershipRequest(
                transferDate,
                List.of(new TransferOwnershipRequest.NewOwnerShare(20L, new BigDecimal("100.00"))),
                20L,
                "HD-CN-01");

        var result = service.transferOwnership(1L, request);

        assertEquals(transferDate, oldOwner.getValidTo());
        assertEquals(42L, oldOwner.getClosedByAccountId());
        assertEquals(NOW, oldOwner.getClosedAt());
        assertEquals(transferDate, oldResp.getValidTo());
        assertEquals(42L, oldResp.getClosedByAccountId());
        assertEquals(NOW, oldResp.getClosedAt());
        assertEquals(1, result.size());
        assertEquals(20L, result.getFirst().ownerPersonId());
        assertEquals(transferDate, result.getFirst().validFrom());

        InOrder order = inOrder(responsibilities, ownerships);
        order.verify(responsibilities).saveAndFlush(oldResp);
        order.verify(ownerships).saveAllAndFlush(List.of(oldOwner));
        order.verify(ownerships).saveAndFlush(any(UnitOwnershipEntity.class));
        order.verify(responsibilities).saveAndFlush(any(BillingResponsibilityEntity.class));
    }

    @Test
    void transferWithoutBillingRepresentativeClosesOldResponsibilityAndCreatesNoNewOne() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        LocalDate initialStart = LocalDate.of(2026, 1, 1);
        LocalDate transferDate = LocalDate.of(2026, 6, 15);

        UnitOwnershipEntity oldOwner = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"), initialStart, null, 42L, NOW);
        ReflectionTestUtils.setField(oldOwner, "id", 100L);
        BillingResponsibilityEntity oldResp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.OWNER, 100L, initialStart, null, null, 42L, NOW);

        when(ownerships.findEffectiveByUnitIdOnDate(1L, transferDate)).thenReturn(List.of(oldOwner));
        when(ownerships.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(oldOwner));
        when(responsibilities.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(oldResp));
        when(responsibilities.findEffectiveByUnitIdOnDate(1L, transferDate))
                .thenReturn(Optional.of(oldResp));
        when(ownerships.saveAndFlush(any(UnitOwnershipEntity.class)))
                .thenAnswer(inv -> {
                    UnitOwnershipEntity saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 101L);
                    return saved;
                });

        var result = service.transferOwnership(
                1L,
                new TransferOwnershipRequest(
                        transferDate,
                        List.of(new TransferOwnershipRequest.NewOwnerShare(20L, new BigDecimal("100.00"))),
                        null,
                        null));

        assertEquals(1, result.size());
        assertEquals(transferDate, oldResp.getValidTo());
        assertEquals(42L, oldResp.getClosedByAccountId());
        assertEquals(NOW, oldResp.getClosedAt());
        verify(responsibilities).saveAndFlush(oldResp);
        verify(responsibilities, never()).saveAndFlush(
                org.mockito.ArgumentMatchers.argThat(r -> r != oldResp));
    }

    @Test
    void backdatedTransferFailsWhenBillingResponsibilityStartsOnOrAfterTransferDate() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        UnitOwnershipEntity ownerA = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"), LocalDate.of(2026, 1, 1), null, 42L, NOW);
        ReflectionTestUtils.setField(ownerA, "id", 100L);
        LocalDate transferDate = LocalDate.of(2026, 2, 15);
        BillingResponsibilityEntity futureResp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.OWNER, 100L, LocalDate.of(2026, 3, 1), null, null, 42L, NOW);
        BillingResponsibilityEntity sameDayResp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.OWNER, 100L, transferDate, null, null, 42L, NOW);

        when(ownerships.findEffectiveByUnitIdOnDate(1L, transferDate)).thenReturn(List.of(ownerA));
        when(ownerships.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(ownerA));

        when(responsibilities.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(futureResp));
        ConflictException strictlyAfter = assertThrows(
                ConflictException.class,
                () -> service.transferOwnership(
                        1L,
                        new TransferOwnershipRequest(
                                transferDate,
                                List.of(new TransferOwnershipRequest.NewOwnerShare(20L, new BigDecimal("100.00"))),
                                20L,
                                "HD-CN-02")));
        assertEquals(PropertyErrors.INVALID_TRANSFER_DATE, strictlyAfter.getCode());

        when(responsibilities.findAllByUnitIdOrderByTimeline(1L)).thenReturn(List.of(sameDayResp));
        ConflictException equalStart = assertThrows(
                ConflictException.class,
                () -> service.transferOwnership(
                        1L,
                        new TransferOwnershipRequest(
                                transferDate,
                                List.of(new TransferOwnershipRequest.NewOwnerShare(20L, new BigDecimal("100.00"))),
                                20L,
                                "HD-CN-03")));
        assertEquals(PropertyErrors.INVALID_TRANSFER_DATE, equalStart.getCode());
    }

    @Test
    void closeOwnershipSetsAuditFieldsAndBlocksActiveLinkedResponsibilityOrInvalidDates() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        UnitOwnershipEntity owner = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"), LocalDate.of(2026, 1, 1), null, 42L, NOW);
        ReflectionTestUtils.setField(owner, "id", 100L);
        when(ownerships.findById(100L)).thenReturn(Optional.of(owner));

        BusinessException futureEnd = assertThrows(
                BusinessException.class,
                () -> service.closeOwnership(1L, 100L, new ClosePeriodRequest(LocalDate.of(2026, 11, 1))));
        assertEquals(PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, futureEnd.getCode());

        BusinessException nonPositiveRange = assertThrows(
                BusinessException.class,
                () -> service.closeOwnership(1L, 100L, new ClosePeriodRequest(LocalDate.of(2026, 1, 1))));
        assertEquals(PropertyErrors.INVALID_EFFECTIVE_PERIOD, nonPositiveRange.getCode());

        when(responsibilities.existsByOwnershipIdExceedingEnd(100L, LocalDate.of(2026, 5, 1)))
                .thenReturn(true);
        ConflictException blocked = assertThrows(
                ConflictException.class,
                () -> service.closeOwnership(1L, 100L, new ClosePeriodRequest(LocalDate.of(2026, 5, 1))));
        assertEquals(PropertyErrors.OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY, blocked.getCode());

        when(responsibilities.existsByOwnershipIdExceedingEnd(100L, LocalDate.of(2026, 5, 1)))
                .thenReturn(false);
        when(ownerships.saveAndFlush(owner)).thenReturn(owner);
        var closed = service.closeOwnership(1L, 100L, new ClosePeriodRequest(LocalDate.of(2026, 5, 1)));
        assertEquals(LocalDate.of(2026, 5, 1), closed.validTo());
        assertEquals(42L, closed.closedByAccountId());
        assertEquals(NOW, closed.closedAt());

        ConflictException alreadyClosed = assertThrows(
                ConflictException.class,
                () -> service.closeOwnership(1L, 100L, new ClosePeriodRequest(LocalDate.of(2026, 5, 1))));
        assertEquals(PropertyErrors.OWNERSHIP_ALREADY_CLOSED, alreadyClosed.getCode());
    }

    @Test
    void closeBillingResponsibilitySetsAuditFieldsAndRejectsInvalidOrAlreadyClosedDates() {
        UnitEntity active = activeUnit(1L);
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        BillingResponsibilityEntity resp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.BUILDING_TENANT, null,
                LocalDate.of(2026, 1, 1), null, "HD-THUE", 42L, NOW);
        ReflectionTestUtils.setField(resp, "id", 200L);
        when(responsibilities.findById(200L)).thenReturn(Optional.of(resp));
        when(responsibilities.saveAndFlush(resp)).thenReturn(resp);

        BusinessException futureEnd = assertThrows(
                BusinessException.class,
                () -> service.closeBillingResponsibility(1L, 200L, new ClosePeriodRequest(LocalDate.of(2026, 11, 1))));
        assertEquals(PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, futureEnd.getCode());

        BusinessException nonPositiveRange = assertThrows(
                BusinessException.class,
                () -> service.closeBillingResponsibility(1L, 200L, new ClosePeriodRequest(LocalDate.of(2026, 1, 1))));
        assertEquals(PropertyErrors.INVALID_EFFECTIVE_PERIOD, nonPositiveRange.getCode());

        var closed = service.closeBillingResponsibility(
                1L, 200L, new ClosePeriodRequest(LocalDate.of(2026, 4, 1)));
        assertEquals(LocalDate.of(2026, 4, 1), closed.validTo());
        assertEquals(42L, closed.closedByAccountId());
        assertNotNull(closed.closedAt());

        ConflictException alreadyClosed = assertThrows(
                ConflictException.class,
                () -> service.closeBillingResponsibility(1L, 200L, new ClosePeriodRequest(LocalDate.of(2026, 4, 1))));
        assertEquals(PropertyErrors.BILLING_RESPONSIBILITY_ALREADY_CLOSED, alreadyClosed.getCode());
    }

    @Test
    void getOwnershipAndGetBillingResponsibilityValidateUnitOwnershipMatch() {
        UnitOwnershipEntity ownedOnUnit2 = new UnitOwnershipEntity(
                2L, 10L, new BigDecimal("100.00"), LocalDate.of(2026, 1, 1), null, 42L, NOW);
        ReflectionTestUtils.setField(ownedOnUnit2, "id", 10L);
        when(ownerships.findById(10L)).thenReturn(Optional.of(ownedOnUnit2));

        assertEquals(10L, service.getOwnership(2L, 10L).id());
        assertThrows(ResourceNotFoundException.class, () -> service.getOwnership(1L, 10L));

        BillingResponsibilityEntity respOnUnit2 = new BillingResponsibilityEntity(
                2L, 10L, ResponsibilityType.OWNER, 10L,
                LocalDate.of(2026, 1, 1), null, "HD", 42L, NOW);
        ReflectionTestUtils.setField(respOnUnit2, "id", 20L);
        when(responsibilities.findById(20L)).thenReturn(Optional.of(respOnUnit2));

        assertEquals(20L, service.getBillingResponsibility(2L, 20L).id());
        assertThrows(ResourceNotFoundException.class, () -> service.getBillingResponsibility(1L, 20L));
    }

    @Test
    void midMonthTransferKeepsOldOwnerForCurrentMonthAndNewOwnerForNextMonth() {
        UnitEntity active = activeUnit(1L);
        when(units.findById(1L)).thenReturn(Optional.of(active));

        LocalDate juneFirst = LocalDate.of(2026, 6, 1);
        LocalDate transferDate = LocalDate.of(2026, 6, 15);
        LocalDate julyFirst = LocalDate.of(2026, 7, 1);

        BillingResponsibilityEntity oldResp = new BillingResponsibilityEntity(
                1L, 10L, ResponsibilityType.OWNER, 100L,
                LocalDate.of(2026, 1, 1), transferDate, null, 42L, NOW);
        BillingResponsibilityEntity newResp = new BillingResponsibilityEntity(
                1L, 20L, ResponsibilityType.OWNER, 101L,
                transferDate, null, null, 42L, NOW);

        when(responsibilities.findEffectiveByUnitIdOnDate(1L, juneFirst))
                .thenReturn(Optional.of(oldResp));
        when(responsibilities.findEffectiveByUnitIdOnDate(1L, julyFirst))
                .thenReturn(Optional.of(newResp));

        var juneRecipient = service.findBillingRecipientForMonth(1L, YearMonth.of(2026, 6));
        var julyRecipient = service.findBillingRecipientForMonth(1L, YearMonth.of(2026, 7));

        assertTrue(juneRecipient.isPresent());
        assertEquals(10L, juneRecipient.get().responsiblePersonId());
        assertTrue(julyRecipient.isPresent());
        assertEquals(20L, julyRecipient.get().responsiblePersonId());
    }

    @Test
    void firstOfMonthBoundaryTransferAssignsNewOwnerOnDayOne() {
        UnitEntity active = activeUnit(1L);
        when(units.findById(1L)).thenReturn(Optional.of(active));

        LocalDate boundaryDate = LocalDate.of(2026, 6, 1);
        UnitOwnershipEntity closedOldOwnership = new UnitOwnershipEntity(
                1L, 10L, new BigDecimal("100.00"),
                LocalDate.of(2026, 1, 1), boundaryDate, 42L, NOW);
        UnitOwnershipEntity openedNewOwnership = new UnitOwnershipEntity(
                1L, 20L, new BigDecimal("100.00"),
                boundaryDate, null, 42L, NOW);

        assertTrue(!closedOldOwnership.isEffectiveOn(boundaryDate));
        assertTrue(openedNewOwnership.isEffectiveOn(boundaryDate));

        BillingResponsibilityEntity newResp = new BillingResponsibilityEntity(
                1L, 20L, ResponsibilityType.OWNER, 101L,
                boundaryDate, null, "HD-CN-0601", 42L, NOW);
        when(responsibilities.findEffectiveByUnitIdOnDate(1L, boundaryDate))
                .thenReturn(Optional.of(newResp));

        var juneRecipient = service.findBillingRecipientForMonth(1L, YearMonth.of(2026, 6));
        assertTrue(juneRecipient.isPresent());
        assertEquals(20L, juneRecipient.get().responsiblePersonId());
    }

    private static UnitEntity activeUnit(long id) {
        UnitEntity unit = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, NOW);
        ReflectionTestUtils.setField(unit, "id", id);
        unit.activate(NOW);
        return unit;
    }
}

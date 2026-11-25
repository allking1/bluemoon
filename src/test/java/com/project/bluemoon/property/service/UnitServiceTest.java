package com.project.bluemoon.property.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.request.UpdateUnitRequest;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.repository.UnitSearchCriteria;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class UnitServiceTest {
    private final UnitRepository units = mock(UnitRepository.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-10-30T00:00:00Z"), ZoneOffset.UTC);
    private final UnitService service = new UnitService(units, currentAccount, clock);

    @BeforeEach
    void setUpActor() {
        when(currentAccount.requireActiveManager()).thenReturn(42L);
        when(currentAccount.requireActiveViewer()).thenReturn(42L);
    }

    @Test
    void createNormalizesCodeAndStartsInDraft() {
        when(units.saveAndFlush(any(UnitEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var result = service.create(new SaveDraftUnitRequest(
                " a-101 ", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50")));

        assertEquals("A-101", result.unitCode());
        assertEquals(UnitStatus.DRAFT, result.status());
        assertEquals(new BigDecimal("75.50"), result.billableAreaM2());
        assertEquals(clock.instant(), result.createdAt());
        assertNull(result.activatedAt());
        verify(units).existsByUnitCode("A-101");
    }

    @Test
    void invalidCodeWithSpacesOrSymbolsIsRejected() {
        BusinessException withSpace = assertThrows(
                BusinessException.class,
                () -> service.create(new SaveDraftUnitRequest(
                        "A 101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"))));
        assertEquals("UNIT_CODE_INVALID", withSpace.getCode());

        BusinessException withSymbol = assertThrows(
                BusinessException.class,
                () -> service.create(new SaveDraftUnitRequest(
                        "A@101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"))));
        assertEquals("UNIT_CODE_INVALID", withSymbol.getCode());
        verify(units, never()).saveAndFlush(any(UnitEntity.class));
    }

    @Test
    void duplicateCodeIsRejectedBeforeSave() {
        when(units.existsByUnitCode("A-101")).thenReturn(true);
        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> service.create(new SaveDraftUnitRequest(
                        "a-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"))));
        assertEquals("UNIT_CODE_ALREADY_EXISTS", ex.getCode());
        verify(units, never()).saveAndFlush(any(UnitEntity.class));
    }

    @Test
    void duplicateCodeFromDatabaseGetsTheSameBusinessCode() {
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry for key 'unit.uq_unit_code'", "23000", 1062);
        when(units.saveAndFlush(any(UnitEntity.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", sql));

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.create(new SaveDraftUnitRequest(
                        "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"))));
        assertEquals("UNIT_CODE_ALREADY_EXISTS", error.getCode());
    }

    @Test
    void foreignKeyFailureIsNotReportedAsDuplicateCode() {
        var sql = new SQLIntegrityConstraintViolationException(
                "Cannot add child row: fk_unit_creator", "23000", 1452);
        when(units.saveAndFlush(any(UnitEntity.class)))
                .thenThrow(new DataIntegrityViolationException("foreign key", sql));

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.create(new SaveDraftUnitRequest(
                        "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"))));
        assertEquals("UNIT_CONSTRAINT", error.getCode());
    }

    @Test
    void draftWithoutAreaCannotActivate() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, null, 42L, clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(draft));

        ConflictException error = assertThrows(
                ConflictException.class, () -> service.activate(1L));

        assertEquals("UNIT_CANNOT_ACTIVATE", error.getCode());
        verify(units, never()).saveAndFlush(any(UnitEntity.class));
    }

    @Test
    void validDraftCanActivate() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(draft));
        when(units.saveAndFlush(draft)).thenReturn(draft);

        var result = service.activate(1L);

        assertEquals(UnitStatus.ACTIVE, result.status());
        assertEquals(clock.instant(), result.activatedAt());
    }

    @Test
    void updateRejectsStaleVersionWithConflict() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        ReflectionTestUtils.setField(draft, "id", 1L);
        ReflectionTestUtils.setField(draft, "version", 2L);
        when(units.lockById(1L)).thenReturn(Optional.of(draft));

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.update(
                        1L,
                        new UpdateUnitRequest(
                                "A-102", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 1L)));

        assertEquals("UNIT_VERSION_CONFLICT", error.getCode());
        verify(units, never()).saveAndFlush(any(UnitEntity.class));
    }

    @Test
    void activeUnitCannotChangeTypeOrArea() {
        UnitEntity active = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        ReflectionTestUtils.setField(active, "id", 1L);
        ReflectionTestUtils.setField(active, "version", 1L);
        active.activate(clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.update(
                        1L,
                        new UpdateUnitRequest(
                                "A-102", (short) 2, UnitType.KIOSK, new BigDecimal("80.00"), 1L)));

        assertEquals("ACTIVE_UNIT_FIELDS_IMMUTABLE", error.getCode());
        assertEquals(new BigDecimal("75.50"), active.getBillableAreaM2());
        verify(units, never()).saveAndFlush(any(UnitEntity.class));
    }

    @Test
    void activeUnitCanUpdateCodeAndFloorWhenAreaAndTypeUnchanged() {
        UnitEntity active = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        ReflectionTestUtils.setField(active, "id", 1L);
        ReflectionTestUtils.setField(active, "version", 1L);
        active.activate(clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(active));
        when(units.findByUnitCode("A-102")).thenReturn(Optional.empty());
        when(units.saveAndFlush(active)).thenReturn(active);

        var result = service.update(
                1L,
                new UpdateUnitRequest(
                        " a-102 ", (short) 2, UnitType.APARTMENT, new BigDecimal("75.500"), 1L));

        assertEquals("A-102", result.unitCode());
        assertEquals((short) 2, result.floorNumber());
        assertEquals(UnitStatus.ACTIVE, result.status());
    }

    @Test
    void deleteDraftRemovesDraftUnit() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, null, 42L, clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(draft));

        service.deleteDraft(1L);

        verify(units).delete(draft);
        verify(units).flush();
    }

    @Test
    void deleteDraftThrowsUnitInUseWhenForeignKeyPreventsDelete() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, null, 42L, clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(draft));
        doThrow(new DataIntegrityViolationException("fk violation")).when(units).flush();

        ConflictException error = assertThrows(
                ConflictException.class, () -> service.deleteDraft(1L));
        assertEquals("UNIT_IN_USE", error.getCode());
    }

    @Test
    void deleteActiveUnitIsRejected() {
        UnitEntity active = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        active.activate(clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        ConflictException error = assertThrows(
                ConflictException.class, () -> service.deleteDraft(1L));

        assertEquals("ONLY_DRAFT_UNIT_CAN_BE_DELETED", error.getCode());
        verify(units, never()).delete(any(UnitEntity.class));
    }

    @Test
    void findSummaryDoesNotRequireHttpActor() {
        UnitEntity active = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        ReflectionTestUtils.setField(active, "id", 7L);
        active.activate(clock.instant());
        when(units.findById(7L)).thenReturn(Optional.of(active));

        var summary = service.findSummary(7L);

        assertEquals(7L, summary.id());
        assertEquals("A-101", summary.unitCode());
        assertEquals(com.project.bluemoon.property.api.UnitType.APARTMENT, summary.unitType());
        assertEquals(new BigDecimal("75.50"), summary.billableAreaM2());
        assertEquals(com.project.bluemoon.property.api.UnitStatus.ACTIVE, summary.status());
        verify(currentAccount, never()).requireActiveManager();
        verify(currentAccount, never()).requireActiveViewer();
    }

    @Test
    void missingUnitThrowsResourceNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> service.get(999L));
        assertThrows(ResourceNotFoundException.class, () -> service.findSummary(999L));
        assertThrows(
                ResourceNotFoundException.class,
                () -> service.update(
                        999L,
                        new UpdateUnitRequest(
                                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 0L)));
        assertThrows(ResourceNotFoundException.class, () -> service.deleteDraft(999L));
        assertThrows(ResourceNotFoundException.class, () -> service.activate(999L));
    }

    @Test
    void invalidPageSizeIsRejected() {
        var filter = new UnitSearchCriteria(null, null, null, null);
        assertEquals(
                "INVALID_PAGE",
                assertThrows(BusinessException.class, () -> service.search(filter, 0, 0)).getCode());
        assertEquals(
                "INVALID_PAGE",
                assertThrows(BusinessException.class, () -> service.search(filter, 0, 101)).getCode());
        assertEquals(
                "INVALID_PAGE",
                assertThrows(BusinessException.class, () -> service.search(filter, -1, 20)).getCode());
    }

    @Test
    void updateDraftUpdatesMutableFields() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, null, 42L, clock.instant());
        ReflectionTestUtils.setField(draft, "id", 1L);
        ReflectionTestUtils.setField(draft, "version", 0L);
        when(units.lockById(1L)).thenReturn(Optional.of(draft));
        when(units.findByUnitCode("B-202")).thenReturn(Optional.empty());
        when(units.saveAndFlush(draft)).thenReturn(draft);
        var change = new UpdateUnitRequest(
                " b-202 ", (short) 2, UnitType.KIOSK, new BigDecimal("12.00"), 0L);

        var result = service.update(1L, change);

        assertEquals("B-202", result.unitCode());
        assertEquals((short) 2, result.floorNumber());
        assertEquals(UnitType.KIOSK, result.unitType());
        assertEquals(new BigDecimal("12.00"), result.billableAreaM2());
        assertEquals(UnitStatus.DRAFT, result.status());
    }

    @Test
    void activeUnitCannotActivateAgain() {
        UnitEntity active = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        active.activate(clock.instant());
        when(units.lockById(1L)).thenReturn(Optional.of(active));

        ConflictException error = assertThrows(
                ConflictException.class, () -> service.activate(1L));

        assertEquals("UNIT_CANNOT_ACTIVATE", error.getCode());
        verify(units, never()).saveAndFlush(active);
    }

    @Test
    void getAndSearchReturnMappedDataInIdOrder() {
        UnitEntity draft = new UnitEntity(
                "A-101", (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"), 42L, clock.instant());
        when(units.findById(1L)).thenReturn(Optional.of(draft));
        var pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "id"));
        when(units.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(draft), pageable, 1));

        assertEquals("A-101", service.get(1L).unitCode());
        var page = service.search(new UnitSearchCriteria(null, null, null, null), 0, 20);
        assertEquals(1, page.items().size());
        assertEquals("A-101", page.items().getFirst().unitCode());
        assertEquals(0, page.page());
        assertEquals(20, page.size());
        assertEquals(1L, page.totalElements());
    }
}

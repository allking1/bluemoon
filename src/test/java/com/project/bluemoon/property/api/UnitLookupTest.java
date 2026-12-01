package com.project.bluemoon.property.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.service.UnitOwnershipService;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class UnitLookupTest {
    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");
    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitOwnershipRepository ownerships = mock(UnitOwnershipRepository.class);
    private final BillingResponsibilityRepository responsibilities =
            mock(BillingResponsibilityRepository.class);
    private final UnitService unitService = new UnitService(
            units,
            mock(CurrentAccount.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UnitOwnershipService ownershipService = new UnitOwnershipService(
            units,
            ownerships,
            responsibilities,
            mock(PersonDirectory.class),
            mock(CurrentAccount.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UnitLookup lookup = new UnitLookupImpl(unitService, ownershipService);

    @Test
    void returnsPublicUnitSummaryForActiveUnit() {
        UnitEntity unit = new UnitEntity(
                "A-101",
                (short) 1,
                UnitType.APARTMENT,
                new BigDecimal("75.50"),
                42L,
                NOW);
        ReflectionTestUtils.setField(unit, "id", 7L);
        unit.activate(NOW);
        when(units.findById(7L)).thenReturn(Optional.of(unit));

        UnitSummary summary = lookup.findSummary(7L);

        assertEquals(7L, summary.id());
        assertEquals("A-101", summary.unitCode());
        assertEquals(com.project.bluemoon.property.api.UnitType.APARTMENT, summary.unitType());
        assertEquals(new BigDecimal("75.50"), summary.billableAreaM2());
        assertEquals(com.project.bluemoon.property.api.UnitStatus.ACTIVE, summary.status());
    }

    @Test
    void throwsNotFoundWhenUnitDoesNotExist() {
        when(units.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> lookup.findSummary(99L));
    }

    @Test
    void findActiveUnitIdsByFloorsIgnoresNullAndOutOfShortRange() {
        when(units.findIdsByStatusAndFloorNumberIn(UnitStatus.ACTIVE, Set.of((short) 1, (short) 2)))
                .thenReturn(List.of(10L, 12L));

        List<Long> result = lookup.findActiveUnitIdsByFloors(
                Arrays.asList(1, 2, null, 40000));

        assertEquals(List.of(10L, 12L), result);
        assertTrue(lookup.findActiveUnitIdsByFloors(List.of()).isEmpty());
    }

    @Test
    void filterActiveUnitIdsReturnsOnlyActiveIds() {
        when(units.findIdsByStatusAndIdIn(UnitStatus.ACTIVE, Set.of(10L, 20L)))
                .thenReturn(List.of(10L));

        Set<Long> result = lookup.filterActiveUnitIds(Arrays.asList(10L, 20L, null, -1L));

        assertEquals(Set.of(10L), result);
        assertTrue(lookup.filterActiveUnitIds(null).isEmpty());
    }

    @Test
    void findActiveOwnerAndBillingPersonIdsDeduplicatesAcrossOwnersAndBilling() {
        LocalDate date = LocalDate.of(2026, 11, 15);
        when(units.findIdsByStatusAndIdIn(UnitStatus.ACTIVE, Set.of(10L, 11L)))
                .thenReturn(List.of(10L));
        when(ownerships.findEffectiveOwnerPersonIdsByUnitIdsOnDate(List.of(10L), date))
                .thenReturn(List.of(100L, 101L));
        when(responsibilities.findEffectiveResponsiblePersonIdsByUnitIdsOnDate(List.of(10L), date))
                .thenReturn(List.of(101L, 102L));

        Set<Long> people = lookup.findActiveOwnerAndBillingPersonIdsByUnitIds(
                List.of(10L, 11L), date);

        assertEquals(Set.of(100L, 101L, 102L), people);
    }

    @Test
    void findActiveOwnerAndBillingPersonIdsRejectsNullEffectiveDate() {
        assertThrows(
                IllegalArgumentException.class,
                () -> lookup.findActiveOwnerAndBillingPersonIdsByUnitIds(List.of(10L), null));
        verifyNoInteractions(units, ownerships, responsibilities);
    }

    @Test
    void findActiveOwnerAndBillingPersonIdsReturnsEmptyWhenNoActiveUnitsMatch() {
        LocalDate date = LocalDate.of(2026, 11, 15);
        when(units.findIdsByStatusAndIdIn(eq(UnitStatus.ACTIVE), any()))
                .thenReturn(List.of());

        Set<Long> people = lookup.findActiveOwnerAndBillingPersonIdsByUnitIds(List.of(99L), date);

        assertTrue(people.isEmpty());
        verifyNoInteractions(ownerships, responsibilities);
    }
}
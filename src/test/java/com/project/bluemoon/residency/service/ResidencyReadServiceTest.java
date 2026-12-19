package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ResidencyReadServiceTest {

    private static final LocalDate EFFECTIVE_ON = LocalDate.of(2026, 12, 1);

    private HouseholdRepository households;
    private HouseholdMembershipRepository memberships;
    private HouseholdOccupancyRepository occupancies;
    private ResidencyReadService service;

    @BeforeEach
    void setUp() {
        households = mock(HouseholdRepository.class);
        memberships = mock(HouseholdMembershipRepository.class);
        occupancies = mock(HouseholdOccupancyRepository.class);
        service = new ResidencyReadService(households, memberships, occupancies);
    }

    @Test
    void filterActiveHouseholdIdsReturnsEmptyWithoutQueryWhenInputNullEmptyOrAllNulls() {
        assertEquals(Set.of(), service.filterActiveHouseholdIds(null));
        assertEquals(Set.of(), service.filterActiveHouseholdIds(List.of()));
        assertEquals(Set.of(), service.filterActiveHouseholdIds(Arrays.asList(null, null)));

        verifyNoInteractions(households, memberships, occupancies);
    }

    @Test
    void filterActiveHouseholdIdsDeduplicatesDropsNullsAndReturnsImmutableSet() {
        Set<Long> expectedInput = new LinkedHashSet<>(List.of(10L, 20L));
        when(households.findIdsByIdInAndStatus(expectedInput, HouseholdStatus.ACTIVE))
                .thenReturn(List.of(10L));

        Set<Long> result = service.filterActiveHouseholdIds(Arrays.asList(10L, null, 20L, 10L));

        assertEquals(Set.of(10L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(30L));
        verify(households).findIdsByIdInAndStatus(expectedInput, HouseholdStatus.ACTIVE);
        verifyNoMoreInteractions(households);
        verifyNoInteractions(memberships, occupancies);
    }

    @Test
    void findActiveMemberPersonIdsThrowsImmediatelyWhenEffectiveOnIsNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveMemberPersonIdsByHouseholdIds(List.of(1L), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveMemberPersonIdsByHouseholdIds(List.of(), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveMemberPersonIdsByHouseholdIds(null, null));

        verifyNoInteractions(households, memberships, occupancies);
    }

    @Test
    void findActiveMemberPersonIdsReturnsEmptyWithoutQueryWhenInputNullEmptyOrAllNulls() {
        assertEquals(Set.of(), service.findActiveMemberPersonIdsByHouseholdIds(null, EFFECTIVE_ON));
        assertEquals(Set.of(), service.findActiveMemberPersonIdsByHouseholdIds(List.of(), EFFECTIVE_ON));
        assertEquals(
                Set.of(),
                service.findActiveMemberPersonIdsByHouseholdIds(
                        Collections.singletonList(null), EFFECTIVE_ON));

        verifyNoInteractions(households, memberships, occupancies);
    }

    @Test
    void findActiveMemberPersonIdsDeduplicatesDropsNullsAndPassesActiveStatus() {
        Set<Long> expectedInput = new LinkedHashSet<>(List.of(1L, 2L));
        when(memberships.findDistinctActiveMemberPersonIdsByHouseholdIds(
                        expectedInput, HouseholdStatus.ACTIVE, EFFECTIVE_ON))
                .thenReturn(List.of(101L, 102L));

        Set<Long> result = service.findActiveMemberPersonIdsByHouseholdIds(
                Arrays.asList(1L, null, 2L, 1L), EFFECTIVE_ON);

        assertEquals(Set.of(101L, 102L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(103L));
        verify(memberships).findDistinctActiveMemberPersonIdsByHouseholdIds(
                expectedInput, HouseholdStatus.ACTIVE, EFFECTIVE_ON);
        verifyNoMoreInteractions(memberships);
        verifyNoInteractions(households, occupancies);
    }

    @Test
    void findActiveResidentPersonIdsThrowsImmediatelyWhenEffectiveOnIsNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveResidentPersonIdsByUnitIds(List.of(5L), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveResidentPersonIdsByUnitIds(List.of(), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveResidentPersonIdsByUnitIds(null, null));

        verifyNoInteractions(households, memberships, occupancies);
    }

    @Test
    void findActiveResidentPersonIdsReturnsEmptyWithoutQueryWhenInputNullEmptyOrAllNulls() {
        assertEquals(Set.of(), service.findActiveResidentPersonIdsByUnitIds(null, EFFECTIVE_ON));
        assertEquals(Set.of(), service.findActiveResidentPersonIdsByUnitIds(List.of(), EFFECTIVE_ON));
        assertEquals(
                Set.of(),
                service.findActiveResidentPersonIdsByUnitIds(
                        Collections.singletonList(null), EFFECTIVE_ON));

        verifyNoInteractions(households, memberships, occupancies);
    }

    @Test
    void findActiveResidentPersonIdsDeduplicatesDropsNullsAndPassesActiveStatus() {
        Set<Long> expectedInput = new LinkedHashSet<>(List.of(5L, 6L));
        when(occupancies.findDistinctActiveResidentPersonIdsByUnitIds(
                        expectedInput, HouseholdStatus.ACTIVE, EFFECTIVE_ON))
                .thenReturn(List.of(201L, 202L));

        Set<Long> result = service.findActiveResidentPersonIdsByUnitIds(
                Arrays.asList(5L, null, 6L, 5L), EFFECTIVE_ON);

        assertEquals(Set.of(201L, 202L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(203L));
        verify(occupancies).findDistinctActiveResidentPersonIdsByUnitIds(
                expectedInput, HouseholdStatus.ACTIVE, EFFECTIVE_ON);
        verifyNoMoreInteractions(occupancies);
        verifyNoInteractions(households, memberships);
    }

    @Test
    void findActiveHouseholdIdByPersonIdValidatesDateNonPositiveIdAndReturnsFirstMatch() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveHouseholdIdByPersonId(10L, null));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findActiveHouseholdIdByPersonId(0L, null));
        assertEquals(Optional.empty(), service.findActiveHouseholdIdByPersonId(0L, EFFECTIVE_ON));
        assertEquals(Optional.empty(), service.findActiveHouseholdIdByPersonId(-5L, EFFECTIVE_ON));
        verifyNoInteractions(households, memberships, occupancies);

        when(memberships.findActiveHouseholdIdsByPersonId(10L, HouseholdStatus.ACTIVE, EFFECTIVE_ON))
                .thenReturn(List.of(77L));
        when(memberships.findActiveHouseholdIdsByPersonId(11L, HouseholdStatus.ACTIVE, EFFECTIVE_ON))
                .thenReturn(List.of());

        assertEquals(Optional.of(77L), service.findActiveHouseholdIdByPersonId(10L, EFFECTIVE_ON));
        assertEquals(Optional.empty(), service.findActiveHouseholdIdByPersonId(11L, EFFECTIVE_ON));
        verify(memberships).findActiveHouseholdIdsByPersonId(10L, HouseholdStatus.ACTIVE, EFFECTIVE_ON);
        verify(memberships).findActiveHouseholdIdsByPersonId(11L, HouseholdStatus.ACTIVE, EFFECTIVE_ON);
        verifyNoMoreInteractions(memberships);
        verifyNoInteractions(households, occupancies);
    }
}

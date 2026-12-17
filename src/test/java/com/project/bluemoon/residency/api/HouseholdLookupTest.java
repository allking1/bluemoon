package com.project.bluemoon.residency.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.service.HouseholdService;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class HouseholdLookupTest {

    private static final Instant NOW = Instant.parse("2026-11-22T01:00:00Z");
    private static final long HOUSEHOLD_ID = 7L;
    private static final String HOUSEHOLD_CODE = "H-007";
    private static final LocalDate STARTED_ON = LocalDate.of(2026, 1, 10);
    private static final LocalDate CLOSED_ON = LocalDate.of(2026, 6, 1);

    private final HouseholdRepository households = mock(HouseholdRepository.class);
    private final HouseholdMembershipRepository memberships = mock(HouseholdMembershipRepository.class);
    private final HouseholdChangeRepository changes = mock(HouseholdChangeRepository.class);
    private final HouseholdOccupancyRepository occupancies = mock(HouseholdOccupancyRepository.class);
    private final PersonDirectory persons = mock(PersonDirectory.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final HouseholdService householdService = new HouseholdService(
            households,
            memberships,
            changes,
            occupancies,
            null,
            null,
            persons,
            currentAccount,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final HouseholdLookup lookup = new HouseholdLookupImpl(householdService);

    @Test
    void throwsInvalidEffectiveDateWhenEffectiveOnIsNull() {
        BusinessException error = assertThrows(
                BusinessException.class,
                () -> lookup.findEligibilityOn(HOUSEHOLD_ID, null));

        assertEquals("INVALID_EFFECTIVE_DATE", error.getCode());
        verifyNoInteractions(households, memberships, changes, occupancies, persons, currentAccount);
    }

    @Test
    void throwsNotFoundWhenHouseholdDoesNotExist() {
        when(households.findById(99L)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> lookup.findEligibilityOn(99L, STARTED_ON));

        verify(households).findById(99L);
        verify(households, never()).findByIdForShare(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(memberships, changes, occupancies, persons, currentAccount);
    }

    @Test
    void returnsIneligibleWhenHouseholdHasNoHeadMembership() {
        when(households.findById(HOUSEHOLD_ID)).thenReturn(Optional.of(activeHousehold()));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.empty());

        HouseholdEligibility result = lookup.findEligibilityOn(HOUSEHOLD_ID, STARTED_ON);

        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.ACTIVE,
                null,
                null,
                STARTED_ON,
                false), result);
        verify(households).findById(HOUSEHOLD_ID);
        verify(households, never()).findByIdForShare(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(changes, occupancies, persons, currentAccount);
    }

    @Test
    void returnsIneligibleOnDayBeforeStartedOn() {
        LocalDate effectiveOn = STARTED_ON.minusDays(1);
        when(households.findById(HOUSEHOLD_ID)).thenReturn(Optional.of(activeHousehold()));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.of(STARTED_ON));

        HouseholdEligibility result = lookup.findEligibilityOn(HOUSEHOLD_ID, effectiveOn);

        assertFalse(result.eligible());
        assertEquals(STARTED_ON, result.startedOn());
        assertNull(result.closedOn());
        assertEquals(HouseholdStatus.ACTIVE, result.status());
        assertEquals(effectiveOn, result.effectiveOn());
        verify(households).findById(HOUSEHOLD_ID);
        verify(households, never()).findByIdForShare(any());
        verify(households, never()).findByIdForUpdate(any());
    }

    @Test
    void returnsEligibleOnStartedOnAndWithinActiveInterval() {
        when(households.findById(HOUSEHOLD_ID)).thenReturn(Optional.of(activeHousehold()));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.of(STARTED_ON));

        HouseholdEligibility onStart = lookup.findEligibilityOn(HOUSEHOLD_ID, STARTED_ON);
        HouseholdEligibility withinActive = lookup.findEligibilityOn(HOUSEHOLD_ID, STARTED_ON.plusDays(45));

        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.ACTIVE,
                STARTED_ON,
                null,
                STARTED_ON,
                true), onStart);
        assertTrue(withinActive.eligible());
        assertEquals(STARTED_ON.plusDays(45), withinActive.effectiveOn());
        assertEquals(HouseholdStatus.ACTIVE, withinActive.status());
        assertNull(withinActive.closedOn());
        verify(households, times(2)).findById(HOUSEHOLD_ID);
        verify(households, never()).findByIdForShare(any());
        verify(households, never()).findByIdForUpdate(any());
    }

    @Test
    void evaluatesHalfOpenBoundsForClosedHouseholdIncludingBackdatedLookup() {
        when(households.findById(HOUSEHOLD_ID)).thenReturn(Optional.of(closedHousehold(CLOSED_ON)));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.of(STARTED_ON));

        HouseholdEligibility dayBeforeClose = lookup.findEligibilityOn(HOUSEHOLD_ID, CLOSED_ON.minusDays(1));
        HouseholdEligibility onCloseDate = lookup.findEligibilityOn(HOUSEHOLD_ID, CLOSED_ON);
        HouseholdEligibility dayAfterClose = lookup.findEligibilityOn(HOUSEHOLD_ID, CLOSED_ON.plusDays(1));

        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON.minusDays(1),
                true), dayBeforeClose);
        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON,
                false), onCloseDate);
        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON.plusDays(1),
                false), dayAfterClose);
        verify(households, times(3)).findById(HOUSEHOLD_ID);
        verify(households, never()).findByIdForShare(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(changes, occupancies, persons, currentAccount);
    }

    @Test
    void findEligibilityOnForShareThrowsInvalidEffectiveDateWhenEffectiveOnIsNull() {
        BusinessException error = assertThrows(
                BusinessException.class,
                () -> lookup.findEligibilityOnForShare(HOUSEHOLD_ID, null));

        assertEquals("INVALID_EFFECTIVE_DATE", error.getCode());
        verifyNoInteractions(households, memberships, changes, occupancies, persons, currentAccount);
    }

    @Test
    void findEligibilityOnForShareThrowsNotFoundWhenHouseholdDoesNotExist() {
        when(households.findByIdForShare(99L)).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> lookup.findEligibilityOnForShare(99L, STARTED_ON));

        verify(households).findByIdForShare(99L);
        verify(households, never()).findById(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(memberships, changes, occupancies, persons, currentAccount);
    }

    @Test
    void findEligibilityOnForShareEvaluatesActiveHouseholdAndAcquiresShareLock() {
        when(households.findByIdForShare(HOUSEHOLD_ID)).thenReturn(Optional.of(activeHousehold()));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.of(STARTED_ON));

        HouseholdEligibility beforeStart = lookup.findEligibilityOnForShare(HOUSEHOLD_ID, STARTED_ON.minusDays(1));
        HouseholdEligibility onStart = lookup.findEligibilityOnForShare(HOUSEHOLD_ID, STARTED_ON);

        assertFalse(beforeStart.eligible());
        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.ACTIVE,
                STARTED_ON,
                null,
                STARTED_ON,
                true), onStart);
        verify(households, times(2)).findByIdForShare(HOUSEHOLD_ID);
        verify(households, never()).findById(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(changes, occupancies, persons, currentAccount);
    }

    @Test
    void findEligibilityOnForShareEvaluatesClosedHouseholdBoundsAndAcquiresShareLock() {
        when(households.findByIdForShare(HOUSEHOLD_ID)).thenReturn(Optional.of(closedHousehold(CLOSED_ON)));
        when(memberships.findEarliestValidFromByHouseholdIdAndRole(HOUSEHOLD_ID, MemberRole.HEAD))
                .thenReturn(Optional.of(STARTED_ON));

        HouseholdEligibility dayBeforeClose =
                lookup.findEligibilityOnForShare(HOUSEHOLD_ID, CLOSED_ON.minusDays(1));
        HouseholdEligibility onCloseDate = lookup.findEligibilityOnForShare(HOUSEHOLD_ID, CLOSED_ON);
        HouseholdEligibility dayAfterClose =
                lookup.findEligibilityOnForShare(HOUSEHOLD_ID, CLOSED_ON.plusDays(1));

        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON.minusDays(1),
                true), dayBeforeClose);
        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON,
                false), onCloseDate);
        assertEquals(new HouseholdEligibility(
                HOUSEHOLD_ID,
                HOUSEHOLD_CODE,
                HouseholdStatus.CLOSED,
                STARTED_ON,
                CLOSED_ON,
                CLOSED_ON.plusDays(1),
                false), dayAfterClose);
        verify(households, times(3)).findByIdForShare(HOUSEHOLD_ID);
        verify(households, never()).findById(any());
        verify(households, never()).findByIdForUpdate(any());
        verifyNoMoreInteractions(households);
        verifyNoInteractions(changes, occupancies, persons, currentAccount);
    }

    private static Household activeHousehold() {
        Household household = Household.create(HOUSEHOLD_CODE, 9L, NOW);
        ReflectionTestUtils.setField(household, "id", HOUSEHOLD_ID);
        return household;
    }

    private static Household closedHousehold(LocalDate closedOn) {
        Household household = activeHousehold();
        household.close(closedOn, 9L, NOW);
        return household;
    }
}

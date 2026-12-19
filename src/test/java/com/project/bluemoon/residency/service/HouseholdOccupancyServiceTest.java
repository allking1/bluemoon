package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdOccupancyChange;
import com.project.bluemoon.residency.entity.OccupancyChangeType;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ParkingCardRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.ConflictException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLTransactionRollbackException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class HouseholdOccupancyServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-22T01:00:00Z");

    private HouseholdRepository households;
    private HouseholdMembershipRepository memberships;
    private HouseholdOccupancyRepository occupancies;
    private HouseholdOccupancyChangeRepository changes;
    private ResidencyLockCoordinator lockCoordinator;
    private UnitLookup unitLookup;
    private CurrentAccount currentAccount;
    private HouseholdOccupancyService service;

    @BeforeEach
    void setUp() {
        households = mock(HouseholdRepository.class);
        memberships = mock(HouseholdMembershipRepository.class);
        occupancies = mock(HouseholdOccupancyRepository.class);
        changes = mock(HouseholdOccupancyChangeRepository.class);
        lockCoordinator = mock(ResidencyLockCoordinator.class);
        unitLookup = mock(UnitLookup.class);
        currentAccount = mock(CurrentAccount.class);
        service = new HouseholdOccupancyService(
                households,
                memberships,
                occupancies,
                changes,
                mock(ParkingCardRepository.class),
                lockCoordinator,
                ResidencyDeadlockRetryExecutor.directForTest(),
                unitLookup,
                currentAccount,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(currentAccount.requireActiveManager()).thenReturn(9L);
    }

    @Test
    void cancelLeaveMapsActiveHouseholdConstraintToOccupancyOverlap() {
        long changeId = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '10' for key 'household_occupancy.uq_occupancy_active_household'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "household_occupancy.uq_occupancy_active_household");
        doThrow(new DataIntegrityViolationException("duplicate", hibernateEx))
                .when(occupancies).flush();

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.cancel(10L, changeId));

        assertEquals("OCCUPANCY_OVERLAP", error.getCode());
        assertEquals("Cannot restore occupancy because it overlaps an existing occupancy period", error.getMessage());
    }

    @Test
    void cancelTransferMapsActiveUnitConstraintToOccupancyOverlap() {
        long changeId = scheduledTransferFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '5' for key 'household_occupancy.uq_occupancy_active_unit'",
                "23000",
                1062);
        doNothing()
                .doThrow(new DataIntegrityViolationException("duplicate unit", sql))
                .when(occupancies).flush();

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.cancel(10L, changeId));

        assertEquals("OCCUPANCY_OVERLAP", error.getCode());
        assertEquals("Cannot restore occupancy because it overlaps an existing occupancy period", error.getMessage());
    }

    @Test
    void cancelOccupancyRethrowsUnidentifiedConstraintWithoutMappingToOverlap() {
        long changeId = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Cannot add or update a child row: a foreign key constraint fails (`bluemoon_test`.`household_occupancy`, CONSTRAINT `fk_occupancy_unit`)",
                "23000",
                1452);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "fk_occupancy_unit");
        var dbError = new DataIntegrityViolationException("fk error", hibernateEx);
        doThrow(dbError).when(occupancies).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancel(10L, changeId));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelOccupancyRethrowsNonOverlapUniqueConstraintWithoutMappingToOverlap() {
        long changeId = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '10-2025-01-01' for key 'household_occupancy.uq_occupancy_household_start'",
                "23000",
                1062);
        var dbError = new DataIntegrityViolationException("other unique", sql);
        doThrow(dbError).when(occupancies).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancel(10L, changeId));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelOccupancyRethrowsWhenConstraintNameAppearsOnlyInDuplicateValue() {
        long changeId = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_occupancy_active_unit' for key 'household_occupancy.uq_occupancy_household_start'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "household_occupancy.uq_occupancy_household_start");
        var dbError = new DataIntegrityViolationException("other unique with misleading value", hibernateEx);
        doThrow(dbError).when(occupancies).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancel(10L, changeId));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelOccupancyRethrowsWhenForKeyClauseIsMissing() {
        long changeId = scheduledLeaveFixture();
        var missingForKeySql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_occupancy_active_household' without key clause",
                "23000",
                1062);
        var missingForKeyError = new DataIntegrityViolationException("missing key", missingForKeySql);
        doThrow(missingForKeyError).when(occupancies).flush();

        DataIntegrityViolationException thrownMissing = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancel(10L, changeId));
        assertSame(missingForKeyError, thrownMissing);
    }

    @Test
    void cancelOccupancyRethrowsWhenForKeyClauseIsAmbiguous() {
        long changeId = scheduledLeaveFixture();
        var ambiguousSql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '5' for key 'uq_occupancy_active_unit' extra",
                "23000",
                1062);
        var ambiguousError = new DataIntegrityViolationException("ambiguous key", ambiguousSql);
        doThrow(ambiguousError).when(occupancies).flush();

        DataIntegrityViolationException thrownAmbiguous = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancel(10L, changeId));
        assertSame(ambiguousError, thrownAmbiguous);
    }

    @Test
    void leaveRetriesOnMysqlDeadlockViaWriteExecutor() {
        long householdId = 10L;
        long occupancyId = 20L;
        long changeId = 40L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate validTo = LocalDate.of(2026, 12, 1);

        Household household = Household.create("H-OCC-LEAVE", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);
        HouseholdOccupancy occupancy = new HouseholdOccupancy(household, 5L, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(occupancy, "id", occupancyId);

        when(households.findByIdForUpdate(householdId))
                .thenThrow(new CannotAcquireLockException(
                        "Deadlock found when trying to get lock",
                        new SQLTransactionRollbackException(
                                "Deadlock found when trying to get lock; try restarting transaction",
                                "40001",
                                1213)))
                .thenReturn(Optional.of(household));
        when(occupancies.findByIdAndHousehold_Id(occupancyId, householdId))
                .thenReturn(Optional.of(occupancy));
        when(changes.saveAndFlush(any(HouseholdOccupancyChange.class))).thenAnswer(invocation -> {
            HouseholdOccupancyChange saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", changeId);
            return saved;
        });

        var response = service.leave(householdId, occupancyId, new LeaveOccupancyRequest(validTo));

        assertEquals(validTo, response.validTo());
        assertEquals(changeId, occupancy.getEndedByChangeId());
        verify(households, times(2)).findByIdForUpdate(householdId);
        verify(changes).saveAndFlush(any(HouseholdOccupancyChange.class));
        verify(occupancies, times(2)).flush();
    }

    private long scheduledLeaveFixture() {
        long householdId = 10L;
        long occupancyId = 20L;
        long changeId = 30L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate effectiveOn = LocalDate.of(2100, 1, 1);

        Household household = Household.create("H-OCC", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);

        HouseholdOccupancy source = new HouseholdOccupancy(household, 5L, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(source, "id", occupancyId);
        source.end(effectiveOn, 9L, NOW);
        source.setEndedByChangeId(changeId);

        HouseholdOccupancyChange change = new HouseholdOccupancyChange(
                household, OccupancyChangeType.LEAVE, effectiveOn, occupancyId, null, 9L, NOW);
        ReflectionTestUtils.setField(change, "id", changeId);

        when(households.findByIdForUpdate(householdId)).thenReturn(Optional.of(household));
        when(changes.findByIdAndHousehold_Id(changeId, householdId)).thenReturn(Optional.of(change));
        when(occupancies.findByIdAndHousehold_Id(occupancyId, householdId)).thenReturn(Optional.of(source));
        when(occupancies.findHouseholdOverlappingOpenEndExceptIds(householdId, occupancyId, validFrom))
                .thenReturn(List.of());
        when(occupancies.findUnitOverlappingOpenEndExceptIds(5L, occupancyId, validFrom))
                .thenReturn(List.of());

        return changeId;
    }

    private long scheduledTransferFixture() {
        long householdId = 10L;
        long sourceId = 20L;
        long targetId = 21L;
        long changeId = 31L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate effectiveOn = LocalDate.of(2100, 1, 1);

        Household household = Household.create("H-OCC", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);

        HouseholdOccupancy source = new HouseholdOccupancy(household, 5L, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(source, "id", sourceId);
        source.end(effectiveOn, 9L, NOW);
        source.setEndedByChangeId(changeId);

        HouseholdOccupancy target = new HouseholdOccupancy(household, 6L, effectiveOn, 9L, NOW);
        ReflectionTestUtils.setField(target, "id", targetId);
        target.setOriginChangeId(changeId);

        HouseholdOccupancyChange change = new HouseholdOccupancyChange(
                household, OccupancyChangeType.TRANSFER, effectiveOn, sourceId, targetId, 9L, NOW);
        ReflectionTestUtils.setField(change, "id", changeId);

        when(households.findByIdForUpdate(householdId)).thenReturn(Optional.of(household));
        when(changes.findByIdAndHousehold_Id(changeId, householdId)).thenReturn(Optional.of(change));
        when(occupancies.findByIdAndHousehold_Id(targetId, householdId)).thenReturn(Optional.of(target));
        when(occupancies.findByIdAndHousehold_Id(sourceId, householdId)).thenReturn(Optional.of(source));
        when(occupancies.findHouseholdOverlappingOpenEndExceptIds(householdId, sourceId, validFrom))
                .thenReturn(List.of());
        when(occupancies.findUnitOverlappingOpenEndExceptIds(5L, sourceId, validFrom))
                .thenReturn(List.of());

        return changeId;
    }
}

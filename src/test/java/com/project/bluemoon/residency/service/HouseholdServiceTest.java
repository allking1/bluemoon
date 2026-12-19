package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdChange;
import com.project.bluemoon.residency.entity.HouseholdChangeType;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class HouseholdServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-22T01:00:00Z");

    private HouseholdRepository households;
    private HouseholdMembershipRepository memberships;
    private HouseholdChangeRepository changes;
    private HouseholdOccupancyRepository occupancies;
    private ResidencyLockCoordinator lockCoordinator;
    private PersonDirectory persons;
    private CurrentAccount currentAccount;
    private HouseholdService service;

    @BeforeEach
    void setUp() {
        households = mock(HouseholdRepository.class);
        memberships = mock(HouseholdMembershipRepository.class);
        changes = mock(HouseholdChangeRepository.class);
        occupancies = mock(HouseholdOccupancyRepository.class);
        lockCoordinator = mock(ResidencyLockCoordinator.class);
        persons = mock(PersonDirectory.class);
        currentAccount = mock(CurrentAccount.class);
        service = new HouseholdService(
                households,
                memberships,
                changes,
                occupancies,
                lockCoordinator,
                ResidencyDeadlockRetryExecutor.directForTest(),
                persons,
                currentAccount,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(currentAccount.requireActiveManager()).thenReturn(9L);
        when(currentAccount.requireActiveManagerOrAccountant()).thenReturn(9L);
    }

    @Test
    void cancelLeaveMapsActivePersonConstraintToOverlapConflict() {
        Fixture fixture = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '15' for key 'household_membership.uq_membership_active_person'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "household_membership.uq_membership_active_person");
        doThrow(new DataIntegrityViolationException("duplicate", hibernateEx))
                .when(memberships).flush();

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));

        assertEquals("CANCELLATION_CONFLICTS_MEMBERSHIP", error.getCode());
        assertEquals("Person already has another membership overlapping the restored period", error.getMessage());
    }

    @Test
    void cancelLeaveRethrowsUnidentifiedForeignKeyConstraint() {
        Fixture fixture = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Cannot add or update a child row: a foreign key constraint fails (`bluemoon_test`.`household_change`, CONSTRAINT `fk_household_change_canceller`)",
                "23000",
                1452);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "fk_household_change_canceller");
        var dbError = new DataIntegrityViolationException("fk error", hibernateEx);
        doThrow(dbError).when(changes).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelLeaveRethrowsOtherUniqueConstraintWithoutMappingToOverlap() {
        Fixture fixture = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '10' for key 'household_change.uq_household_change_active_source'",
                "23000",
                1062);
        var dbError = new DataIntegrityViolationException("other unique", sql);
        doThrow(dbError).when(changes).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelLeaveMapsSchemaAndTablePrefixedOrBareConstraintName() {
        Fixture fixture = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '15' for key 'bluemoon_test.household_membership.uq_membership_active_person'",
                "23000",
                1062);
        doThrow(new DataIntegrityViolationException("duplicate", sql))
                .when(memberships).flush();

        ConflictException error = assertThrows(
                ConflictException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));

        assertEquals("CANCELLATION_CONFLICTS_MEMBERSHIP", error.getCode());
        assertEquals("Person already has another membership overlapping the restored period", error.getMessage());
    }

    @Test
    void cancelLeaveRethrowsWhenConstraintNameAppearsOnlyInDuplicateValue() {
        Fixture fixture = scheduledLeaveFixture();
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_membership_active_person' for key 'household_change.uq_household_change_active_source'",
                "23000",
                1062);
        var dbError = new DataIntegrityViolationException("other unique with misleading value", sql);
        doThrow(dbError).when(changes).flush();

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));

        assertSame(dbError, thrown);
    }

    @Test
    void cancelLeaveRethrowsWhenConstraintNameIsMissing() {
        Fixture fixture = scheduledLeaveFixture();
        var missingKeySql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_membership_active_person' for key ''",
                "23000",
                1062);
        var missingKeyError = new DataIntegrityViolationException("missing key", missingKeySql);
        doThrow(missingKeyError).when(memberships).flush();

        DataIntegrityViolationException thrownMissing = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));
        assertSame(missingKeyError, thrownMissing);
    }

    @Test
    void cancelLeaveRethrowsWhenConstraintNameIsAmbiguous() {
        Fixture fixture = scheduledLeaveFixture();
        var ambiguousSql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '15' for key 'uq_membership_active_person_v2'",
                "23000",
                1062);
        var ambiguousError = new DataIntegrityViolationException("ambiguous key", ambiguousSql);
        doThrow(ambiguousError).when(memberships).flush();

        DataIntegrityViolationException thrownAmbiguous = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.cancelLeave(fixture.householdId(), fixture.membershipId()));
        assertSame(ambiguousError, thrownAmbiguous);
    }

    @Test
    void searchBatchesHeadsEscapesLikeWildcardsAndSelectsCurrentOrNearestFutureHead() {
        Household activeCurrent = Household.create("H_100%\\A", 9L, NOW);
        ReflectionTestUtils.setField(activeCurrent, "id", 1L);
        Household activeFuture = Household.create("H_FUTURE", 9L, NOW);
        ReflectionTestUtils.setField(activeFuture, "id", 2L);
        Household closed = Household.create("H_CLOSED", 9L, NOW);
        ReflectionTestUtils.setField(closed, "id", 3L);
        closed.close(LocalDate.of(2026, 11, 20), 9L, NOW);

        // Today in Asia/Ho_Chi_Minh for 2026-11-22T01:00:00Z is 2026-11-22.
        HouseholdMembership pastHead = HouseholdMembership.createHead(
                activeCurrent, 101L, LocalDate.of(2025, 1, 1), 9L, NOW);
        ReflectionTestUtils.setField(pastHead, "id", 11L);
        pastHead.end(LocalDate.of(2026, 11, 22), 9L, NOW);

        HouseholdMembership currentHead = HouseholdMembership.createHead(
                activeCurrent, 102L, LocalDate.of(2026, 11, 22), 9L, NOW);
        ReflectionTestUtils.setField(currentHead, "id", 12L);

        HouseholdMembership nearestFutureHead = HouseholdMembership.createHead(
                activeFuture, 201L, LocalDate.of(2026, 12, 1), 9L, NOW);
        ReflectionTestUtils.setField(nearestFutureHead, "id", 21L);
        HouseholdMembership laterFutureHead = HouseholdMembership.createHead(
                activeFuture, 202L, LocalDate.of(2027, 1, 1), 9L, NOW);
        ReflectionTestUtils.setField(laterFutureHead, "id", 22L);

        when(households.search(eq("%h\\_100\\%\\\\%"), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(activeCurrent, activeFuture, closed)));
        when(memberships.findByHouseholdIdsAndRoleOrdered(List.of(1L, 2L), MemberRole.HEAD))
                .thenReturn(List.of(pastHead, currentHead, nearestFutureHead, laterFutureHead));

        var page = service.search(" H_100%\\ ", null, 0, 20);

        assertEquals(3, page.items().size());
        assertEquals(12L, page.items().get(0).headMembershipId());
        assertEquals(102L, page.items().get(0).headPersonId());
        assertEquals(21L, page.items().get(1).headMembershipId());
        assertEquals(201L, page.items().get(1).headPersonId());
        assertNull(page.items().get(2).headMembershipId());
        verify(memberships).findByHouseholdIdsAndRoleOrdered(List.of(1L, 2L), MemberRole.HEAD);
        verify(memberships, never()).findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(any(), any());
    }

    @Test
    void leaveMemberRetriesOnMysqlDeadlockViaWriteExecutor() {
        long householdId = 10L;
        long membershipId = 20L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate validTo = LocalDate.of(2026, 12, 1);

        Household household = Household.create("H-LEAVE", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);
        HouseholdMembership member = HouseholdMembership.createMember(household, 15L, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(member, "id", membershipId);

        when(households.findByIdForUpdate(householdId))
                .thenThrow(deadlock1213())
                .thenReturn(Optional.of(household));
        when(memberships.findByIdAndHouseholdIdForUpdate(membershipId, householdId))
                .thenReturn(Optional.of(member));

        var response = service.leaveMember(householdId, membershipId, new LeaveHouseholdMemberRequest(validTo));

        assertEquals(validTo, response.validTo());
        verify(households, times(2)).findByIdForUpdate(householdId);
        verify(changes).save(any(HouseholdChange.class));
        verify(memberships).flush();
    }

    @Test
    void closeRetriesOnMysqlDeadlockViaWriteExecutor() {
        long householdId = 10L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate closedOn = LocalDate.of(2026, 11, 22);

        Household household = Household.create("H-CLOSE", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);
        HouseholdMembership head = HouseholdMembership.createHead(household, 15L, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(head, "id", 21L);

        when(households.findByIdForUpdate(householdId))
                .thenThrow(deadlock1213())
                .thenReturn(Optional.of(household));
        when(memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId))
                .thenReturn(List.of(head));
        when(occupancies.hasOccupancyAfter(householdId, closedOn)).thenReturn(false);

        var response = service.close(householdId, new CloseHouseholdRequest(closedOn));

        assertEquals(HouseholdStatus.CLOSED, response.status());
        assertEquals(closedOn, response.closedOn());
        assertEquals(closedOn, head.getValidTo());
        verify(households, times(2)).findByIdForUpdate(householdId);
        verify(memberships).flush();
        verify(households).flush();
    }

    private static CannotAcquireLockException deadlock1213() {
        return new CannotAcquireLockException(
                "Deadlock found when trying to get lock",
                new SQLTransactionRollbackException(
                        "Deadlock found when trying to get lock; try restarting transaction",
                        "40001",
                        1213));
    }

    private Fixture scheduledLeaveFixture() {
        long householdId = 10L;
        long membershipId = 20L;
        long personId = 15L;
        LocalDate validFrom = LocalDate.of(2025, 1, 1);
        LocalDate leaveDate = LocalDate.of(2100, 1, 1);

        Household household = Household.create("H-TEST", 9L, NOW);
        ReflectionTestUtils.setField(household, "id", householdId);

        HouseholdMembership member = HouseholdMembership.createMember(
                household, personId, validFrom, 9L, NOW);
        ReflectionTestUtils.setField(member, "id", membershipId);
        member.end(leaveDate, 9L, NOW);

        HouseholdChange change = HouseholdChange.leave(household, member, leaveDate, 9L, NOW);
        ReflectionTestUtils.setField(change, "id", 30L);

        when(households.findByIdForUpdate(householdId)).thenReturn(Optional.of(household));
        when(memberships.findByIdAndHousehold_Id(membershipId, householdId))
                .thenReturn(Optional.of(member));
        when(memberships.findByIdAndHouseholdIdForUpdate(membershipId, householdId))
                .thenReturn(Optional.of(member));
        when(changes.findByHousehold_IdAndTypeAndSourceMembershipIdAndCancelledAtIsNull(
                householdId, HouseholdChangeType.LEAVE, membershipId))
                .thenReturn(Optional.of(change));
        when(memberships.findOtherOverlappingOpenEndedPeriodIds(personId, membershipId, validFrom))
                .thenReturn(List.of());

        return new Fixture(householdId, membershipId);
    }

    private record Fixture(long householdId, long membershipId) {}
}

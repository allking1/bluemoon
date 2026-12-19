package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitStatus;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.response.MyHouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.security.CurrentAccount;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class MyHouseholdServiceTest {

    // 2026-12-09T17:00:00Z == 2026-12-10T00:00:00+07:00 (Asia/Ho_Chi_Minh)
    private static final Instant VN_MIDNIGHT_DEC_10 = Instant.parse("2026-12-09T17:00:00Z");
    private static final LocalDate VN_DEC_10 = LocalDate.of(2026, 12, 10);

    private HouseholdMembershipRepository memberships;
    private HouseholdOccupancyRepository occupancies;
    private PersonDirectory persons;
    private UnitLookup unitLookup;
    private CurrentAccount currentAccount;
    private MyHouseholdService service;

    @BeforeEach
    void setUp() {
        memberships = mock(HouseholdMembershipRepository.class);
        occupancies = mock(HouseholdOccupancyRepository.class);
        persons = mock(PersonDirectory.class);
        unitLookup = mock(UnitLookup.class);
        currentAccount = mock(CurrentAccount.class);
        service = new MyHouseholdService(
                memberships,
                occupancies,
                persons,
                unitLookup,
                currentAccount,
                Clock.fixed(VN_MIDNIGHT_DEC_10, ZoneOffset.UTC));
    }

    @Test
    void returnsNotInHouseholdWhenAccountHasNoLinkedPerson() {
        when(currentAccount.requireActiveAccount("USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(10L, null, Set.of("USER")));

        MyHouseholdResponse response = service.getMyHousehold();

        assertFalse(response.inHousehold());
        assertNull(response.household());
        assertNull(response.myMembershipId());
        assertNull(response.myRole());
        assertEquals(List.of(), response.members());
        assertNull(response.currentOccupancy());
        verifyNoInteractions(memberships, occupancies, persons, unitLookup);
    }

    @Test
    void returnsNotInHouseholdWhenResidentHasNoEffectiveActiveMembershipTodayInVietnamZone() {
        when(currentAccount.requireActiveAccount("USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(10L, 100L, Set.of("USER")));
        when(memberships.findEffectiveMembershipsByPersonId(100L, HouseholdStatus.ACTIVE, VN_DEC_10))
                .thenReturn(List.of());

        MyHouseholdResponse response = service.getMyHousehold();

        assertFalse(response.inHousehold());
        assertNull(response.household());
        assertEquals(List.of(), response.members());
        assertNull(response.currentOccupancy());
        verify(memberships).findEffectiveMembershipsByPersonId(100L, HouseholdStatus.ACTIVE, VN_DEC_10);
        verifyNoInteractions(occupancies, persons, unitLookup);
    }

    @Test
    void returnsHouseholdMembersWithNamesAndCurrentOccupancyForEffectiveMember() {
        when(currentAccount.requireActiveAccount("USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(20L, 200L, Set.of("USER")));

        Household household = household(7L, "H-001");
        HouseholdMembership head = headMembership(12L, household, 100L, LocalDate.of(2026, 11, 11));
        HouseholdMembership member = memberMembership(18L, household, 200L, "Vợ", LocalDate.of(2026, 12, 1));
        HouseholdOccupancy occupancy = occupancy(9L, household, 4L, LocalDate.of(2026, 11, 11));

        when(memberships.findEffectiveMembershipsByPersonId(200L, HouseholdStatus.ACTIVE, VN_DEC_10))
                .thenReturn(List.of(member));
        when(memberships.findEffectiveByHouseholdId(7L, VN_DEC_10))
                .thenReturn(List.of(head, member));
        when(persons.findSummariesByIds(List.of(100L, 200L)))
                .thenReturn(Map.of(
                        100L, new PersonSummary(100L, "Nguyễn Văn A"),
                        200L, new PersonSummary(200L, "Trần Thị B")));
        when(occupancies.findEffectiveByHouseholdId(7L, VN_DEC_10))
                .thenReturn(List.of(occupancy));
        when(unitLookup.findSummary(4L))
                .thenReturn(new UnitSummary(4L, "A-101", UnitType.APARTMENT, new BigDecimal("72.50"), UnitStatus.ACTIVE));

        MyHouseholdResponse response = service.getMyHousehold();

        assertTrue(response.inHousehold());
        assertNotNull(response.household());
        assertEquals(7L, response.household().householdId());
        assertEquals("H-001", response.household().householdCode());
        assertEquals(HouseholdStatus.ACTIVE, response.household().status());
        assertEquals(12L, response.household().headMembershipId());
        assertEquals(100L, response.household().headPersonId());
        assertEquals(LocalDate.of(2026, 11, 11), response.household().validFrom());
        assertNull(response.household().closedOn());
        assertEquals(18L, response.myMembershipId());
        assertEquals(MemberRole.MEMBER, response.myRole());

        assertEquals(2, response.members().size());
        assertEquals("Nguyễn Văn A", response.members().get(0).fullName());
        assertEquals(MemberRole.HEAD, response.members().get(0).role());
        assertEquals("Trần Thị B", response.members().get(1).fullName());
        assertEquals(MemberRole.MEMBER, response.members().get(1).role());
        assertEquals("Vợ", response.members().get(1).relationshipToHead());

        assertNotNull(response.currentOccupancy());
        assertEquals(9L, response.currentOccupancy().occupancyId());
        assertEquals(4L, response.currentOccupancy().unitId());
        assertEquals("A-101", response.currentOccupancy().unitCode());
        assertEquals(UnitType.APARTMENT, response.currentOccupancy().unitType());
        assertEquals(LocalDate.of(2026, 11, 11), response.currentOccupancy().validFrom());
        assertNull(response.currentOccupancy().validTo());
    }

    @Test
    void returnsNullCurrentOccupancyWhenActiveHouseholdHasNoEffectiveUnit() {
        when(currentAccount.requireActiveAccount("USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(10L, 100L, Set.of("USER")));

        Household household = household(8L, "H-002");
        HouseholdMembership head = headMembership(15L, household, 100L, LocalDate.of(2026, 11, 1));

        when(memberships.findEffectiveMembershipsByPersonId(100L, HouseholdStatus.ACTIVE, VN_DEC_10))
                .thenReturn(List.of(head));
        when(memberships.findEffectiveByHouseholdId(8L, VN_DEC_10))
                .thenReturn(List.of(head));
        when(persons.findSummariesByIds(List.of(100L)))
                .thenReturn(Map.of(100L, new PersonSummary(100L, "Chủ Hộ")));
        when(occupancies.findEffectiveByHouseholdId(8L, VN_DEC_10))
                .thenReturn(List.of());

        MyHouseholdResponse response = service.getMyHousehold();

        assertTrue(response.inHousehold());
        assertEquals(15L, response.myMembershipId());
        assertEquals(MemberRole.HEAD, response.myRole());
        assertEquals(1, response.members().size());
        assertNull(response.currentOccupancy());
        verifyNoInteractions(unitLookup);
    }

    @Test
    void roleDenialPreventsRepositoryAndCrossModuleCalls() {
        when(currentAccount.requireActiveAccount("USER"))
                .thenThrow(new AccessDeniedException("Forbidden"));

        assertThrows(AccessDeniedException.class, () -> service.getMyHousehold());
        verifyNoInteractions(memberships, occupancies, persons, unitLookup);
    }

    private static Household household(long id, String code) {
        Household h = Household.create(code, 2L, Instant.parse("2026-11-11T08:00:00Z"));
        ReflectionTestUtils.setField(h, "id", id);
        return h;
    }

    private static HouseholdMembership headMembership(
            long id, Household household, long personId, LocalDate validFrom) {
        HouseholdMembership m = HouseholdMembership.createHead(
                household, personId, validFrom, 2L, Instant.parse("2026-11-11T08:00:00Z"));
        ReflectionTestUtils.setField(m, "id", id);
        return m;
    }

    private static HouseholdMembership memberMembership(
            long id, Household household, long personId, String relation, LocalDate validFrom) {
        HouseholdMembership m = HouseholdMembership.createMember(
                household, personId, relation, validFrom, 2L, Instant.parse("2026-12-01T08:00:00Z"));
        ReflectionTestUtils.setField(m, "id", id);
        return m;
    }

    private static HouseholdOccupancy occupancy(
            long id, Household household, long unitId, LocalDate validFrom) {
        HouseholdOccupancy o = new HouseholdOccupancy(
                household, unitId, validFrom, 2L, Instant.parse("2026-11-11T08:00:00Z"));
        ReflectionTestUtils.setField(o, "id", id);
        return o;
    }
}

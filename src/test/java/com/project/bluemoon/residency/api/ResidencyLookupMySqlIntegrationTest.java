package com.project.bluemoon.residency.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class ResidencyLookupMySqlIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository householdChanges;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private ResidencyLockRepository residencyLocks;
    @Autowired private ResidencyLookup residencyLookup;

    private ResidencyTestFixtures fixtures;
    private String managerToken;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc,
                mapper,
                jdbcTemplate,
                passwordEncoder,
                transactionTemplate,
                clock,
                households,
                memberships,
                householdChanges,
                occupancies,
                occupancyChanges,
                residencyLocks);
        managerToken = fixtures.createActiveAccount("MANAGER", "rlookup").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void filterActiveHouseholdIdsHandlesActiveUnassignedFutureClosedDuplicateAndEmptyInputs()
            throws Exception {
        LocalDate base = fixtures.today().minusDays(30);

        long headWithUnit = newPerson("head-unit");
        long householdWithUnit = createHousehold("HU", headWithUnit, base);
        long unit = newUnit("U1");
        moveIn(householdWithUnit, unit, base);

        long headWithoutUnit = newPerson("head-nounit");
        long householdWithoutUnit = createHousehold("HNU", headWithoutUnit, base);

        long headFuture = newPerson("head-future");
        long futureHousehold = createHousehold("HF", headFuture, fixtures.today().plusDays(10));

        long headClosed = newPerson("head-closed");
        long closedHousehold = createHousehold("HC", headClosed, base);
        closeHousehold(closedHousehold, base.plusDays(5));

        Set<Long> filtered = residencyLookup.filterActiveHouseholdIds(Arrays.asList(
                householdWithUnit,
                null,
                householdWithoutUnit,
                futureHousehold,
                householdWithUnit,
                closedHousehold,
                999_999_999L));

        assertEquals(Set.of(householdWithUnit, householdWithoutUnit, futureHousehold), filtered);
        assertEquals(Set.of(), residencyLookup.filterActiveHouseholdIds(null));
        assertEquals(Set.of(), residencyLookup.filterActiveHouseholdIds(List.of()));
        assertEquals(Set.of(), residencyLookup.filterActiveHouseholdIds(Collections.singletonList(null)));
    }

    @Test
    void findActiveMemberPersonIdsCoversHeadMemberUnassignedClosedBoundariesHeadTransferAndBatch()
            throws Exception {
        LocalDate base = fixtures.today().minusDays(60);

        // Household 1: ACTIVE, no unit attached; verifies HEAD + MEMBER join/leave half-open [validFrom, validTo).
        long head1 = newPerson("h1-head");
        long memberJoinLeave = newPerson("h1-jl");
        long memberFuture = newPerson("h1-fut");
        long household1 = createHousehold("M1", head1, base);
        long memberJoinLeaveId = addMember(household1, memberJoinLeave, base.plusDays(5));
        leaveMember(household1, memberJoinLeaveId, base.plusDays(20));
        addMember(household1, memberFuture, base.plusDays(25));

        // Household 2: ACTIVE, assigned to a unit; verifies head transfer keeps both members distinct.
        long head2 = newPerson("h2-head");
        long member2 = newPerson("h2-mem");
        long household2 = createHousehold("M2", head2, base);
        long unit2 = newUnit("M2");
        moveIn(household2, unit2, base);
        long member2MembershipId = addMember(household2, member2, base.plusDays(2));
        transferHead(household2, member2MembershipId, base.plusDays(15));

        // Household 3: ACTIVE, HEAD starts in the future.
        long headFuture = newPerson("h3-fut");
        LocalDate futureStart = fixtures.today().plusDays(10);
        long futureHousehold = createHousehold("M3", headFuture, futureStart);

        // Household 4: CLOSED on base + 10; excluded even for effectiveOn strictly before closedOn.
        long headClosed = newPerson("h4-closed-h");
        long memberClosed = newPerson("h4-closed-m");
        long closedHousehold = createHousehold("M4", headClosed, base);
        addMember(closedHousehold, memberClosed, base.plusDays(1));
        closeHousehold(closedHousehold, base.plusDays(10));

        // Unassigned household boundaries on Household 1
        assertEquals(
                Set.of(),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.minusDays(1)));
        assertEquals(
                Set.of(head1),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(List.of(household1), base));
        assertEquals(
                Set.of(head1),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(4)));
        assertEquals(
                Set.of(head1, memberJoinLeave),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(5)));
        assertEquals(
                Set.of(head1, memberJoinLeave),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(19)));
        assertEquals(
                Set.of(head1),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(20)));
        assertEquals(
                Set.of(head1),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(24)));
        assertEquals(
                Set.of(head1, memberFuture),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household1), base.plusDays(25)));

        // Head transfer day on Household 2
        assertEquals(
                Set.of(head2, member2),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household2), base.plusDays(14)));
        assertEquals(
                Set.of(head2, member2),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household2), base.plusDays(15)));
        assertEquals(
                Set.of(head2, member2),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(household2), base.plusDays(16)));

        // Future household: active ID exists, no active members yet before start date, active on start date
        assertEquals(Set.of(futureHousehold), residencyLookup.filterActiveHouseholdIds(List.of(futureHousehold)));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(futureHousehold), futureStart.minusDays(1)));
        assertEquals(
                Set.of(headFuture),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(futureHousehold), futureStart));

        // Closed household excluded even on historical date when members were active
        assertEquals(
                Set.of(),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        List.of(closedHousehold), base.plusDays(5)));

        // Batch query with duplicates, null element, closed household, and unknown ID
        assertEquals(
                Set.of(head1, memberFuture, head2, member2),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        Arrays.asList(household1, null, household2, household1, closedHousehold, 999_999_999L),
                        base.plusDays(25)));

        // Empty / null inputs and null effectiveOn validation
        assertEquals(Set.of(), residencyLookup.findActiveMemberPersonIdsByHouseholdIds(null, base));
        assertEquals(Set.of(), residencyLookup.findActiveMemberPersonIdsByHouseholdIds(List.of(), base));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        Collections.singletonList(null), base));
        assertThrows(
                IllegalArgumentException.class,
                () -> residencyLookup.findActiveMemberPersonIdsByHouseholdIds(List.of(household1), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> residencyLookup.findActiveMemberPersonIdsByHouseholdIds(List.of(), null));
    }

    @Test
    void findActiveResidentPersonIdsCoversTransferDayLeaveClosedHouseholdAndMembershipBoundaries()
            throws Exception {
        LocalDate base = fixtures.today().minusDays(60);
        LocalDate transferDate = base.plusDays(15);

        long unitA = newUnit("RA");
        long unitB = newUnit("RB");
        long unitC = newUnit("RC");
        long unitHistoriedClosed = newUnit("RD");
        long unitUnoccupied = newUnit("RE");

        // Household A: moves into unitA at base + 2, transfers to unitB on transferDate (base + 15)
        long headA = newPerson("ra-head");
        long memberA = newPerson("ra-mem");
        long householdA = createHousehold("RA", headA, base);
        long memberAMembershipId = addMember(householdA, memberA, base.plusDays(5));
        leaveMember(householdA, memberAMembershipId, base.plusDays(25));
        moveIn(householdA, unitA, base.plusDays(2));
        transferOccupancy(householdA, unitB, transferDate);

        // Household B: occupies unitC from base + 10 until base + 30; memberB leaves on base + 18
        long headB = newPerson("rb-head");
        long memberB = newPerson("rb-mem");
        long householdB = createHousehold("RB", headB, base);
        long memberBMembershipId = addMember(householdB, memberB, base);
        long occupancyBId = moveIn(householdB, unitC, base.plusDays(10));
        leaveMember(householdB, memberBMembershipId, base.plusDays(18));
        leaveOccupancy(householdB, occupancyBId, base.plusDays(30));

        // Household U: active but never assigned to a unit
        long headUnassigned = newPerson("ru-head");
        createHousehold("RU", headUnassigned, base);

        // Household C: occupied unitHistoriedClosed from base + 1 to base + 10, then closed on base + 10
        long headClosed = newPerson("rc-head");
        long householdClosed = createHousehold("RC", headClosed, base);
        long closedOccupancyId = moveIn(householdClosed, unitHistoriedClosed, base.plusDays(1));
        leaveOccupancy(householdClosed, closedOccupancyId, base.plusDays(10));
        closeHousehold(householdClosed, base.plusDays(10));

        // Before unitA move-in: household membership is active at base + 1, but occupancy starts at base + 2
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), base.plusDays(1)));

        // On unitA move-in day (base + 2), only headA is active; memberA starts on base + 5
        assertEquals(
                Set.of(headA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), base.plusDays(2)));
        assertEquals(
                Set.of(headA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), base.plusDays(4)));
        assertEquals(
                Set.of(headA, memberA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), base.plusDays(5)));

        // Day before unit transfer (transferDate - 1): still in unitA, not yet in unitB
        assertEquals(
                Set.of(headA, memberA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), transferDate.minusDays(1)));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitB), transferDate.minusDays(1)));

        // Exact unit transfer date: old occupancy validTo == transferDate is excluded, new validFrom == transferDate is included
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(unitA), transferDate));
        assertEquals(
                Set.of(headA, memberA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(unitB), transferDate));

        // Day after transfer: still only in unitB
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitA), transferDate.plusDays(1)));
        assertEquals(
                Set.of(headA, memberA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitB), transferDate.plusDays(1)));

        // Member leave boundary while household A remains in unitB (base + 24 vs base + 25)
        assertEquals(
                Set.of(headA, memberA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitB), base.plusDays(24)));
        assertEquals(
                Set.of(headA),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitB), base.plusDays(25)));

        // Household B on unitC: member leaves at base + 18, household leaves unitC at base + 30
        assertEquals(
                Set.of(headB, memberB),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitC), base.plusDays(17)));
        assertEquals(
                Set.of(headB),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitC), base.plusDays(18)));
        assertEquals(
                Set.of(headB),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitC), base.plusDays(29)));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitC), base.plusDays(30)));

        // Closed household excluded even during historical occupancy before closedOn
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitHistoriedClosed), base.plusDays(5)));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        List.of(unitUnoccupied), transferDate));

        // Batch across multiple units with duplicates, null element, unoccupied unit, and unknown unit
        assertEquals(
                Set.of(headA, memberA, headB, memberB),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        Arrays.asList(
                                unitA,
                                unitB,
                                null,
                                unitC,
                                unitB,
                                unitHistoriedClosed,
                                unitUnoccupied,
                                999_999_999L),
                        transferDate));

        // Empty / null inputs and null effectiveOn validation
        assertEquals(Set.of(), residencyLookup.findActiveResidentPersonIdsByUnitIds(null, transferDate));
        assertEquals(Set.of(), residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(), transferDate));
        assertEquals(
                Set.of(),
                residencyLookup.findActiveResidentPersonIdsByUnitIds(
                        Collections.singletonList(null), transferDate));
        assertThrows(
                IllegalArgumentException.class,
                () -> residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(unitB), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(), null));
    }

    @Test
    void findActiveHouseholdIdByPersonIdCoversHeadMemberBoundariesTransferClosedAndInvalidInputs()
            throws Exception {
        LocalDate base = fixtures.today().minusDays(40);

        // Household 1: ACTIVE, HEAD + MEMBER who joins at base+5 and leaves at base+20
        long head1 = newPerson("ah-head1");
        long member1 = newPerson("ah-mem1");
        long household1 = createHousehold("AH1", head1, base);
        long member1Id = addMember(household1, member1, base.plusDays(5));
        leaveMember(household1, member1Id, base.plusDays(20));

        // Household 2: ACTIVE with HEAD_TRANSFER on base+10
        long head2 = newPerson("ah-head2");
        long member2 = newPerson("ah-mem2");
        long household2 = createHousehold("AH2", head2, base);
        long member2Id = addMember(household2, member2, base.plusDays(2));
        transferHead(household2, member2Id, base.plusDays(10));

        // Household 3: CLOSED on base+10
        long headClosed = newPerson("ah-closed-h");
        long householdClosed = createHousehold("AH3", headClosed, base);
        closeHousehold(householdClosed, base.plusDays(10));

        // Unassigned person with no membership
        long lonePerson = newPerson("ah-lone");

        // HEAD boundaries
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(head1, base.minusDays(1)));
        assertEquals(Optional.of(household1), residencyLookup.findActiveHouseholdIdByPersonId(head1, base));

        // MEMBER half-open [validFrom, validTo) boundaries
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(member1, base.plusDays(4)));
        assertEquals(Optional.of(household1), residencyLookup.findActiveHouseholdIdByPersonId(member1, base.plusDays(5)));
        assertEquals(Optional.of(household1), residencyLookup.findActiveHouseholdIdByPersonId(member1, base.plusDays(19)));
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(member1, base.plusDays(20)));

        // Both members still resolve to household2 across HEAD_TRANSFER date
        assertEquals(Optional.of(household2), residencyLookup.findActiveHouseholdIdByPersonId(head2, base.plusDays(10)));
        assertEquals(Optional.of(household2), residencyLookup.findActiveHouseholdIdByPersonId(member2, base.plusDays(10)));

        // CLOSED household returns empty even on historical date before closedOn
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(headClosed, base.plusDays(5)));

        // Lone, unknown, and non-positive personId
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(lonePerson, base));
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(999_999_999L, base));
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(0L, base));
        assertEquals(Optional.empty(), residencyLookup.findActiveHouseholdIdByPersonId(-1L, base));

        // Null effectiveOn fails fast
        assertThrows(
                IllegalArgumentException.class,
                () -> residencyLookup.findActiveHouseholdIdByPersonId(head1, null));
    }

    private long newPerson(String label) throws Exception {
        return fixtures.createPerson(managerToken, "RL " + label + " " + fixtures.suffix());
    }

    private long newUnit(String code) throws Exception {
        return fixtures.createUnit(
                managerToken,
                "RL-" + code + "-" + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT,
                true);
    }

    private long createHousehold(String code, long headPersonId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                "RL-" + code + "-" + fixtures.suffix().substring(0, 8),
                                headPersonId,
                                validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Create household failed: " + result.getResponse().getContentAsString());
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long addMember(long householdId, long personId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(personId, validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Add member failed: " + result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString()).path("membershipId").asLong();
    }

    private void leaveMember(long householdId, long membershipId, LocalDate validTo) throws Exception {
        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave", householdId, membershipId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(validTo))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Leave member failed: " + result.getResponse().getContentAsString());
    }

    private void transferHead(long householdId, long newHeadMembershipId, LocalDate transferDate)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new TransferHouseholdHeadRequest(newHeadMembershipId, transferDate))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Transfer head failed: " + result.getResponse().getContentAsString());
    }

    private void closeHousehold(long householdId, LocalDate closedOn) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(closedOn))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Close household failed: " + result.getResponse().getContentAsString());
    }

    private long moveIn(long householdId, long unitId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(unitId, validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Move in failed: " + result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString()).path("occupancyId").asLong();
    }

    private void transferOccupancy(long householdId, long targetUnitId, LocalDate transferDate)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new TransferOccupancyRequest(targetUnitId, transferDate))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Transfer occupancy failed: " + result.getResponse().getContentAsString());
    }

    private void leaveOccupancy(long householdId, long occupancyId, LocalDate validTo) throws Exception {
        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/occupancies/{oid}/leave", householdId, occupancyId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(validTo))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Leave occupancy failed: " + result.getResponse().getContentAsString());
    }

    private String bearer() {
        return "Bearer " + managerToken;
    }
}

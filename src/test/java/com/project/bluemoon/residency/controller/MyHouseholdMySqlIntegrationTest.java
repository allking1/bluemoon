package com.project.bluemoon.residency.controller;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.List;
import java.util.Locale;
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
class MyHouseholdMySqlIntegrationTest {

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

    private ResidencyTestFixtures fixtures;
    private String adminToken;
    private String managerToken;
    private String accountantToken;
    private String prefix;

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
        prefix = ("MYH-" + fixtures.suffix().substring(0, 8)).toUpperCase(Locale.ROOT);
        adminToken = fixtures.createActiveAccount("ADMIN", "myh_admin").token();
        managerToken = fixtures.createActiveAccount("MANAGER", "myh_mgr").token();
        accountantToken = fixtures.createActiveAccount("ACCOUNTANT", "myh_acc").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void enforcesAuthenticationAndUserRoleOnMyHouseholdEndpoint() throws Exception {
        mvc.perform(get("/api/v1/households/my"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));

        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));

        String pendingToken = fixtures.createPendingAccountToken();
        for (String deniedToken : List.of(adminToken, managerToken, accountantToken, pendingToken)) {
            mvc.perform(get("/api/v1/households/my")
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                    .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));
        }

        // Staff holding dual role (MANAGER + USER) is permitted to view their own household
        var dualRole = fixtures.createActiveAccountWithRoles(List.of("MANAGER", "USER"), "myh_dual");
        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + dualRole.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(false)))
                .andExpect(jsonPath("$.household").doesNotExist())
                .andExpect(jsonPath("$.members.length()", is(0)));
    }

    @Test
    void returnsCurrentHouseholdMembersAndOccupancyForHeadAndMemberWhileExcludingHistoricalAndFutureRecords()
            throws Exception {
        LocalDate today = fixtures.today();
        LocalDate start = today.minusDays(30);

        long headPersonId = fixtures.createPerson(managerToken, "Nguyễn Chủ Hộ " + prefix);
        long memberPersonId = fixtures.createPerson(managerToken, "Trần Thành Viên " + prefix);
        long formerPersonId = fixtures.createPerson(managerToken, "Lê Đã Rời " + prefix);
        long futurePersonId = fixtures.createPerson(managerToken, "Phạm Tương Lai " + prefix);

        var headAccount = fixtures.createActiveAccountForPerson(headPersonId, List.of("USER"), "head");
        var memberAccount = fixtures.createActiveAccountForPerson(memberPersonId, List.of("USER"), "member");
        var formerAccount = fixtures.createActiveAccountForPerson(formerPersonId, List.of("USER"), "former");
        var futureAccount = fixtures.createActiveAccountForPerson(futurePersonId, List.of("USER"), "future");

        String householdCode = prefix + "-H1";
        long householdId = createHousehold(householdCode, headPersonId, start);
        long memberMembershipId = addMember(householdId, memberPersonId, "Vợ", start.plusDays(5));
        // Scheduled future leave does NOT remove member today ([validFrom, validTo))
        leaveMember(householdId, memberMembershipId, today.plusDays(5));

        long formerMembershipId = addMember(householdId, formerPersonId, "Con", start.plusDays(1));
        leaveMember(householdId, formerMembershipId, today); // validTo == today -> excluded today

        addMember(householdId, futurePersonId, "Bố", today.plusDays(1)); // validFrom > today -> excluded today

        // Before move-in: currentOccupancy is null
        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + memberAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(true)))
                .andExpect(jsonPath("$.household.householdId", is((int) householdId)))
                .andExpect(jsonPath("$.household.householdCode", is(householdCode)))
                .andExpect(jsonPath("$.household.status", is("ACTIVE")))
                .andExpect(jsonPath("$.household.headPersonId", is((int) headPersonId)))
                .andExpect(jsonPath("$.myMembershipId", is((int) memberMembershipId)))
                .andExpect(jsonPath("$.myRole", is("MEMBER")))
                .andExpect(jsonPath("$.members.length()", is(2)))
                .andExpect(jsonPath("$.members[0].personId", is((int) headPersonId)))
                .andExpect(jsonPath("$.members[0].fullName", is("Nguyễn Chủ Hộ " + prefix)))
                .andExpect(jsonPath("$.members[0].role", is("HEAD")))
                .andExpect(jsonPath("$.members[1].personId", is((int) memberPersonId)))
                .andExpect(jsonPath("$.members[1].fullName", is("Trần Thành Viên " + prefix)))
                .andExpect(jsonPath("$.members[1].role", is("MEMBER")))
                .andExpect(jsonPath("$.members[1].relationshipToHead", is("Vợ")))
                .andExpect(jsonPath("$.members[1].validTo", is(today.plusDays(5).toString())))
                .andExpect(jsonPath("$.currentOccupancy").doesNotExist());

        // Move into unitA and transfer to unitB effective today -> currentOccupancy reflects unitB
        String unitACode = prefix + "-A1";
        String unitBCode = prefix + "-B1";
        long unitAId = fixtures.createUnit(managerToken, unitACode, UnitType.APARTMENT, true);
        long unitBId = fixtures.createUnit(managerToken, unitBCode, UnitType.PENTHOUSE, true);
        moveIn(householdId, unitAId, start.plusDays(2));
        transferOccupancy(householdId, unitBId, today);

        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + headAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(true)))
                .andExpect(jsonPath("$.myRole", is("HEAD")))
                .andExpect(jsonPath("$.members.length()", is(2)))
                .andExpect(jsonPath("$.currentOccupancy.unitId", is((int) unitBId)))
                .andExpect(jsonPath("$.currentOccupancy.unitCode", is(unitBCode)))
                .andExpect(jsonPath("$.currentOccupancy.unitType", is("PENTHOUSE")))
                .andExpect(jsonPath("$.currentOccupancy.validFrom", is(today.toString())))
                .andExpect(jsonPath("$.currentOccupancy.validTo").doesNotExist());

        // Former member (validTo == today) and future member (validFrom > today) both see inHousehold=false
        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + formerAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(false)))
                .andExpect(jsonPath("$.household").doesNotExist())
                .andExpect(jsonPath("$.members.length()", is(0)));

        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + futureAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(false)))
                .andExpect(jsonPath("$.household").doesNotExist())
                .andExpect(jsonPath("$.members.length()", is(0)));
    }

    @Test
    void reflectsHeadTransferAndReturnsNotInHouseholdAfterHouseholdClosed() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate start = today.minusDays(20);

        long oldHeadId = fixtures.createPerson(managerToken, "Chủ Cũ " + prefix);
        long newHeadId = fixtures.createPerson(managerToken, "Chủ Mới " + prefix);
        var oldHeadAccount = fixtures.createActiveAccountForPerson(oldHeadId, List.of("USER"), "oldh");
        var newHeadAccount = fixtures.createActiveAccountForPerson(newHeadId, List.of("USER"), "newh");

        long householdId = createHousehold(prefix + "-H2", oldHeadId, start);
        long newHeadMemberId = addMember(householdId, newHeadId, "Con", start.plusDays(2));
        long unitId = fixtures.createUnit(managerToken, prefix + "-U2", UnitType.APARTMENT, true);
        long occupancyId = moveIn(householdId, unitId, start.plusDays(1));

        // Transfer HEAD effective yesterday so we can verify today's roles and then close on today
        transferHead(householdId, newHeadMemberId, today.minusDays(1));

        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + newHeadAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(true)))
                .andExpect(jsonPath("$.myRole", is("HEAD")))
                .andExpect(jsonPath("$.household.headPersonId", is((int) newHeadId)))
                .andExpect(jsonPath("$.members.length()", is(2)))
                .andExpect(jsonPath("$.members[0].personId", is((int) newHeadId)))
                .andExpect(jsonPath("$.members[0].role", is("HEAD")))
                .andExpect(jsonPath("$.members[1].personId", is((int) oldHeadId)))
                .andExpect(jsonPath("$.members[1].role", is("MEMBER")));

        mvc.perform(get("/api/v1/households/my")
                        .header("Authorization", "Bearer " + oldHeadAccount.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inHousehold", is(true)))
                .andExpect(jsonPath("$.myRole", is("MEMBER")))
                .andExpect(jsonPath("$.household.headPersonId", is((int) newHeadId)));

        // Close occupancy & household on today -> household is CLOSED, residents see inHousehold=false
        leaveOccupancy(householdId, occupancyId, today);
        closeHousehold(householdId, today);

        for (String token : List.of(oldHeadAccount.token(), newHeadAccount.token())) {
            mvc.perform(get("/api/v1/households/my")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.inHousehold", is(false)))
                    .andExpect(jsonPath("$.household").doesNotExist())
                    .andExpect(jsonPath("$.myMembershipId").doesNotExist())
                    .andExpect(jsonPath("$.myRole").doesNotExist())
                    .andExpect(jsonPath("$.members.length()", is(0)))
                    .andExpect(jsonPath("$.currentOccupancy").doesNotExist());
        }
    }

    private long createHousehold(String code, long headPersonId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new CreateHouseholdRequest(code, headPersonId, validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Create household failed: " + result.getResponse().getContentAsString());
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long addMember(long householdId, long personId, String relation, LocalDate validFrom)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new AddHouseholdMemberRequest(personId, validFrom, relation))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Add member failed: " + result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString()).path("membershipId").asLong();
    }

    private void leaveMember(long householdId, long membershipId, LocalDate validTo) throws Exception {
        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave", householdId, membershipId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(validTo))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Leave member failed: " + result.getResponse().getContentAsString());
    }

    private void transferHead(long householdId, long newHeadMembershipId, LocalDate transferDate)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new TransferHouseholdHeadRequest(newHeadMembershipId, transferDate))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Transfer head failed: " + result.getResponse().getContentAsString());
    }

    private void closeHousehold(long householdId, LocalDate closedOn) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(closedOn))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Close household failed: " + result.getResponse().getContentAsString());
    }

    private long moveIn(long householdId, long unitId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", "Bearer " + managerToken)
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
                        .header("Authorization", "Bearer " + managerToken)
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
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(validTo))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Leave occupancy failed: " + result.getResponse().getContentAsString());
    }
}

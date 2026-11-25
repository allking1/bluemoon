package com.project.bluemoon.residency.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HouseholdControllerIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository changes;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private HouseholdRepository households;
    @Autowired private ResidencyLockRepository residencyLocks;

    private ResidencyTestFixtures fixtures;
    private long managerAccountId;
    private String adminToken;
    private String managerToken;
    private String accountantToken;
    private String userToken;
    private Long headPersonId;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, objectMapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, changes, occupancies, occupancyChanges, residencyLocks);

        adminToken = fixtures.createActiveAccount("ADMIN", "admin").token();
        var manager = fixtures.createActiveAccount("MANAGER", "manager");
        managerAccountId = manager.accountId();
        managerToken = manager.token();
        accountantToken = fixtures.createActiveAccount("ACCOUNTANT", "accountant").token();
        userToken = fixtures.createActiveAccount("USER", "user").token();
        headPersonId = fixtures.createPerson(managerToken, "Head " + fixtures.suffix());
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void createsHouseholdAndHeadTogether() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", headPersonId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.householdId", notNullValue()))
                .andExpect(jsonPath("$.headMembershipId", notNullValue()))
                .andExpect(jsonPath("$.householdCode", is("H-001")))
                .andExpect(jsonPath("$.headPersonId", is(headPersonId.intValue())))
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andReturn();
        long householdId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        assertEquals(1, householdsCreatedByTestCount());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
    }

    @Test
    void acceptsPastAndFutureHeadStartDates() throws Exception {
        MvcResult pastResult = create("H-PAST", headPersonId, LocalDate.of(2000, 1, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom", is("2000-01-01")))
                .andReturn();
        long pastId = householdIdOf(pastResult);

        Long futureHeadId = fixtures.createPerson(managerToken, "Future head");
        MvcResult futureResult = create("H-FUTURE", futureHeadId, LocalDate.of(2100, 1, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom", is("2100-01-01")))
                .andReturn();
        long futureId = householdIdOf(futureResult);

        assertEquals(2, householdsCreatedByTestCount());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(pastId).size());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(futureId).size());
    }

    @Test
    void rejectsUnauthorizedAndNonManager() throws Exception {
        mvc.perform(post("/api/v1/households")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", headPersonId)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", headPersonId)))
                .andExpect(status().isForbidden());
        assertEquals(0, householdsCreatedByTestCount());
    }

    @Test
    void rejectsMissingPersonWithoutCreatingHousehold() throws Exception {
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", Long.MAX_VALUE)))
                .andExpect(status().isNotFound());
        assertEquals(0, householdsCreatedByTestCount());
    }

    @Test
    void rejectsDuplicateCodeAndOverlappingHeadMembership() throws Exception {
        long householdId = createdHouseholdId("H-001", headPersonId);
        long otherPersonId = fixtures.createPerson(managerToken, "Another head");
        create(" h-001 ", otherPersonId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("HOUSEHOLD_CODE_EXISTS")));
        create("H-002", headPersonId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("PERSON_MEMBERSHIP_OVERLAP")));
        assertEquals(1, householdsCreatedByTestCount());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
    }

    @Test
    void validatesRequestBeforeWriting() throws Exception {
        create("  ", headPersonId).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"householdCode\":\"H-001\",\"headPersonId\":" + headPersonId
                                + ",\"validFrom\":null}"))
                .andExpect(status().isBadRequest());
        assertEquals(0, householdsCreatedByTestCount());
    }

    @Test
    void managerReadsHouseholdAndPagedMembershipHistory() throws Exception {
        long householdId = createdHouseholdId(
                "H-READ", headPersonId, LocalDate.of(1990, 1, 1));
        Long pastMemberId = fixtures.createPerson(managerToken, "Past member");
        Long futureMemberId = fixtures.createPerson(managerToken, "Future member");
        addMember(householdId, pastMemberId, LocalDate.of(2000, 1, 1), managerToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role", is("MEMBER")))
                .andExpect(jsonPath("$.validFrom", is("2000-01-01")));
        addMember(householdId, futureMemberId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom", is("2100-01-01")));

        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdCode", is("H-READ")))
                .andExpect(jsonPath("$.headPersonId", is(headPersonId.intValue())));
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .param("page", "0").param("size", "2")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].personId", is(headPersonId.intValue())))
                .andExpect(jsonPath("$.items[1].personId", is(pastMemberId.intValue())))
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.totalPages", is(2)));
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .param("page", "1").param("size", "2")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page", is(1)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.items[0].personId", is(futureMemberId.intValue())));
    }

    @Test
    void rejectsAnonymousNonManagerAndDisabledManager() throws Exception {
        long householdId = createdHouseholdId("H-AUTH", headPersonId);
        Long memberId = fixtures.createPerson(managerToken, "Member");
        mvc.perform(get("/api/v1/households/{id}", householdId))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        addMember(householdId, memberId, LocalDate.of(2026, 11, 11), userToken)
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddHouseholdMemberRequest(
                                memberId, LocalDate.of(2026, 11, 11)))))
                .andExpect(status().isUnauthorized());

        String pendingToken = fixtures.createPendingAccountToken();
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        addMember(householdId, memberId, LocalDate.of(2026, 11, 11), pendingToken)
                .andExpect(status().isForbidden());

        var secondManager = fixtures.createActiveAccount("MANAGER", "mgr2");
        fixtures.disableAccount(adminToken, secondManager.accountId());
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + secondManager.token()))
                .andExpect(status().isUnauthorized());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
    }

    @Test
    void missingResourcesAndOverlappingMemberReturnErrorsWithoutWriting() throws Exception {
        long householdId = createdHouseholdId("H-FIRST", headPersonId);
        Long secondHeadId = fixtures.createPerson(managerToken, "Second head");
        long secondHouseholdId = createdHouseholdId("H-SECOND", secondHeadId);
        Long memberId = fixtures.createPerson(managerToken, "Shared member");

        mvc.perform(get("/api/v1/households/{id}", Long.MAX_VALUE)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/households/{id}/memberships", Long.MAX_VALUE)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());
        addMember(Long.MAX_VALUE, memberId, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isNotFound());
        addMember(householdId, Long.MAX_VALUE, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isNotFound());
        addMember(householdId, headPersonId, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("PERSON_MEMBERSHIP_OVERLAP")));

        addMember(householdId, memberId, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isCreated());
        addMember(secondHouseholdId, memberId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("PERSON_MEMBERSHIP_OVERLAP")));
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(1, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(secondHouseholdId).size());
    }

    @Test
    void validatesMembershipBodyAndPageBounds() throws Exception {
        long householdId = createdHouseholdId("H-VALIDATION", headPersonId);
        Long memberId = fixtures.createPerson(managerToken, "Boundary member");
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .param("page", "-1")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .param("size", "101")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity());
        addMember(householdId, -1L, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personId\":1,\"validFrom\":null}"))
                .andExpect(status().isBadRequest());
        addMember(householdId, memberId, LocalDate.of(2026, 11, 10), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("MEMBER_BEFORE_HEAD")));
        addMember(householdId, memberId, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isCreated());
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
    }

    @Test
    void memberCanLeaveOnPastOrFutureDateAndHistoryIsPreserved() throws Exception {
        long householdId = createdHouseholdId("H-LEAVE", headPersonId, LocalDate.of(2020, 1, 1));
        Long memberPersonId = fixtures.createPerson(managerToken, "Leaving member");
        MvcResult added = addMember(householdId, memberPersonId,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long membershipId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();

        leave(householdId, membershipId, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("INVALID_MEMBERSHIP_END")));
        leave(householdId, membershipId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo", is("2100-01-01")));
        leave(householdId, membershipId, LocalDate.of(2022, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("MEMBERSHIP_ALREADY_ENDED")));
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(LocalDate.of(2100, 1, 1), memberships.findById(membershipId).orElseThrow().getValidTo());
        assertNotNull(memberships.findById(membershipId).orElseThrow().getEndedByAccountId());

        Long anotherPersonId = fixtures.createPerson(managerToken, "Past leaver");
        MvcResult another = addMember(householdId, anotherPersonId,
                LocalDate.of(2021, 2, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long anotherMembershipId = objectMapper.readTree(another.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(householdId, anotherMembershipId, LocalDate.of(2022, 1, 1), managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo", is("2022-01-01")));
    }

    @Test
    void headTransferKeepsBothRoleHistoriesAndFutureTransferKeepsCurrentHead() throws Exception {
        long householdId = createdHouseholdId("H-TRANSFER", headPersonId, LocalDate.of(2020, 1, 1));
        Long nextHeadId = fixtures.createPerson(managerToken, "Next head");
        MvcResult added = addMember(householdId, nextHeadId,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long memberMembershipId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();

        transfer(householdId, memberMembershipId, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("INVALID_TRANSFER_DATE")));
        transfer(householdId, memberMembershipId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changeId", notNullValue()))
                .andExpect(jsonPath("$.type", is("HEAD_TRANSFER")));
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headPersonId", is(headPersonId.intValue())));
        assertEquals(4, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(2, memberships.findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(
                householdId, MemberRole.HEAD).size());
        assertEquals(LocalDate.of(2100, 1, 1),
                memberships.findById(memberMembershipId).orElseThrow().getValidTo());
        Long laterMemberId = fixtures.createPerson(managerToken, "Member before scheduled transfer");
        addMember(householdId, laterMemberId, LocalDate.of(2022, 1, 1), managerToken)
                .andExpect(status().isCreated());
        close(householdId, fixtures.today(), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CLOSE_CONFLICTS_HISTORY")));
        mvc.perform(get("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(5)));
    }

    @Test
    void closesHouseholdAtomicallyAndRejectsHistoryConflicts() throws Exception {
        long householdId = createdHouseholdId("H-CLOSE", headPersonId, LocalDate.of(2020, 1, 1));
        Long memberPersonId = fixtures.createPerson(managerToken, "Member to close");
        addMember(householdId, memberPersonId, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isCreated());
        LocalDate today = fixtures.today();
        close(householdId, today.plusDays(1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("INVALID_CLOSE_DATE")));
        close(householdId, LocalDate.of(2020, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CLOSE_CONFLICTS_HISTORY")));
        close(householdId, today, managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CLOSED")))
                .andExpect(jsonPath("$.closedOn", is(today.toString())))
                .andExpect(jsonPath("$.headPersonId").doesNotExist());
        assertEquals(0, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                .stream().filter(m -> m.getValidTo() == null).count());
        close(householdId, today, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("HOUSEHOLD_CLOSED")));
    }

    @Test
    void newMutationsEnforceHouseholdAndManagerBoundaries() throws Exception {
        long householdId = createdHouseholdId("H-BOUNDARY", headPersonId);
        long headMembershipId = memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                .getFirst().getId();
        leave(householdId, headMembershipId, LocalDate.of(2027, 1, 1), managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("MEMBERSHIP_NOT_MEMBER")));
        leave(householdId, Long.MAX_VALUE, LocalDate.of(2027, 1, 1), managerToken)
                .andExpect(status().isNotFound());
        close(householdId, fixtures.today(), userToken)
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"closedOn\":\"2026-11-12\"}"))
                .andExpect(status().isUnauthorized());
        transfer(householdId, Long.MAX_VALUE, LocalDate.of(2027, 1, 1), managerToken)
                .andExpect(status().isNotFound());
        cancelLeave(householdId, headMembershipId, userToken)
                .andExpect(status().isForbidden());
        cancelTransfer(householdId, Long.MAX_VALUE, userToken)
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/households/{id}/changes", householdId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, headMembershipId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cancelsFutureLeaveAndKeepsWhoScheduledAndCancelledIt() throws Exception {
        long householdId = createdHouseholdId("H-CANCEL-LEAVE", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long personId = fixtures.createPerson(managerToken, "Scheduled leaver");
        MvcResult added = addMember(householdId, personId,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long memberId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(householdId, memberId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk());

        cancelLeave(householdId, memberId, managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type", is("LEAVE")))
                .andExpect(jsonPath("$.effectiveOn", is("2100-01-01")))
                .andExpect(jsonPath("$.recordedByAccountId", notNullValue()))
                .andExpect(jsonPath("$.cancelledByAccountId", notNullValue()))
                .andExpect(jsonPath("$.cancelledAt", notNullValue()));
        var reopened = memberships.findById(memberId).orElseThrow();
        assertNull(reopened.getValidTo());
        assertNull(reopened.getEndedAt());
        mvc.perform(get("/api/v1/households/{id}/changes", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].cancelledAt", notNullValue()));
        cancelLeave(householdId, memberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_NOT_SCHEDULED")));
        close(householdId, fixtures.today(), managerToken)
                .andExpect(status().isOk());
    }

    @Test
    void cancelsFutureTransferOnlyAfterDependentLeaveIsCancelled() throws Exception {
        long householdId = createdHouseholdId("H-CANCEL-TRANSFER", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long nextHead = fixtures.createPerson(managerToken, "Scheduled head");
        MvcResult added = addMember(householdId, nextHead,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long memberId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        MvcResult scheduledTransfer = transfer(householdId, memberId,
                LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk()).andReturn();
        long changeId = objectMapper.readTree(scheduledTransfer.getResponse().getContentAsString())
                .path("changeId").asLong();
        var scheduled = memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId);
        long promotedId = scheduled.stream().filter(m -> m.getRole() == MemberRole.HEAD
                        && m.getValidFrom().equals(LocalDate.of(2100, 1, 1)))
                .findFirst().orElseThrow().getId();
        long demotedId = scheduled.stream().filter(m -> m.getRole() == MemberRole.MEMBER
                        && m.getPersonId().equals(headPersonId))
                .findFirst().orElseThrow().getId();
        leave(householdId, demotedId, LocalDate.of(2101, 1, 1), managerToken)
                .andExpect(status().isOk());
        cancelTransfer(householdId, changeId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_DEPENDENCY")));
        cancelLeave(householdId, demotedId, managerToken).andExpect(status().isOk());
        cancelTransfer(householdId, changeId, managerToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type", is("HEAD_TRANSFER")))
                .andExpect(jsonPath("$.changeId", is((int) changeId)))
                .andExpect(jsonPath("$.cancelledAt", notNullValue()));
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertNull(memberships.findById(promotedId).orElse(null));
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headPersonId", is(headPersonId.intValue())));
        mvc.perform(get("/api/v1/households/{id}/changes", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));
    }

    @Test
    void headTransferCancellationRejectsAnotherHouseholdAndLeaveChange() throws Exception {
        long first = createdHouseholdId("H-CHANGE-FIRST", headPersonId,
                LocalDate.of(2020, 1, 1));
        long secondHead = fixtures.createPerson(managerToken, "Other household head");
        long second = createdHouseholdId("H-CHANGE-SECOND", secondHead,
                LocalDate.of(2020, 1, 1));
        long memberPerson = fixtures.createPerson(managerToken, "Scheduled leaver");
        MvcResult added = addMember(first, memberPerson, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isCreated()).andReturn();
        long membershipId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, membershipId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk());
        long leaveChangeId = changes.findByHousehold_Id(first, Pageable.unpaged())
                .getContent().getFirst().getId();

        cancelTransfer(second, leaveChangeId, managerToken)
                .andExpect(status().isNotFound());
        cancelTransfer(first, leaveChangeId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_NOT_SCHEDULED")));
        assertNull(changes.findById(leaveChangeId).orElseThrow().getCancelledAt());
    }

    @Test
    void rejectsCancellationAfterEffectiveDateOrWhenAnotherMembershipDependsOnLeave()
            throws Exception {
        long first = createdHouseholdId("H-CANCEL-BOUND-A", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long leaver = fixtures.createPerson(managerToken, "Past leaver");
        MvcResult added = addMember(first, leaver,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long memberId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, memberId, LocalDate.of(2022, 1, 1), managerToken).andExpect(status().isOk());
        cancelLeave(first, memberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CANCELLATION_ALREADY_EFFECTIVE")))
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_ALREADY_EFFECTIVE")))
                .andExpect(jsonPath("$.detail",
                        is("Only scheduled changes with a future effective date can be cancelled")));

        Long secondHead = fixtures.createPerson(managerToken, "Other head");
        long second = createdHouseholdId("H-CANCEL-BOUND-B", secondHead,
                LocalDate.of(2020, 1, 1));
        Long futureLeaver = fixtures.createPerson(managerToken, "Future leaver");
        MvcResult futureAdded = addMember(first, futureLeaver,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long futureMemberId = objectMapper.readTree(futureAdded.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, futureMemberId, LocalDate.of(2100, 1, 1), managerToken).andExpect(status().isOk());
        addMember(second, futureLeaver, LocalDate.of(2101, 1, 1), managerToken)
                .andExpect(status().isCreated());
        cancelLeave(first, futureMemberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CANCELLATION_CONFLICTS_MEMBERSHIP")))
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_CONFLICTS_MEMBERSHIP")))
                .andExpect(jsonPath("$.detail",
                        is("Person already has another membership overlapping the restored period")));

        mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        "not-a-number", futureMemberId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));
    }

    @Test
    void chainedFutureHeadTransfersMustBeCancelledInReverseOrder() throws Exception {
        long householdId = createdHouseholdId("H-CHAIN", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long nextHead = fixtures.createPerson(managerToken, "Chain next head");
        MvcResult added = addMember(householdId, nextHead,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long nextHeadMemberId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        MvcResult firstTransfer = transfer(householdId, nextHeadMemberId,
                LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk()).andReturn();
        long firstChangeId = objectMapper.readTree(firstTransfer.getResponse().getContentAsString())
                .path("changeId").asLong();
        var firstSchedule = memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId);
        long firstDemotedId = firstSchedule.stream().filter(m -> m.getRole() == MemberRole.MEMBER
                        && m.getPersonId().equals(headPersonId))
                .findFirst().orElseThrow().getId();
        MvcResult secondTransfer = transfer(householdId, firstDemotedId,
                LocalDate.of(2101, 1, 1), managerToken)
                .andExpect(status().isOk()).andReturn();
        long secondChangeId = objectMapper.readTree(secondTransfer.getResponse().getContentAsString())
                .path("changeId").asLong();
        cancelTransfer(householdId, firstChangeId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_DEPENDENCY")));
        cancelTransfer(householdId, secondChangeId, managerToken)
                .andExpect(status().isOk());
        cancelTransfer(householdId, firstChangeId, managerToken)
                .andExpect(status().isOk());
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
    }

    @Test
    void searchesHouseholdsSavesRelationshipToHeadAndGrantsAccountantReadOnlyAccess() throws Exception {
        long activeId = createdHouseholdId("H-ALPHA-1", headPersonId, LocalDate.of(2020, 1, 1));
        Long secondHeadId = fixtures.createPerson(managerToken, "Second Head");
        long closedId = createdHouseholdId("H-BETA-2", secondHeadId, LocalDate.of(2020, 1, 1));
        close(closedId, fixtures.today(), managerToken)
                .andExpect(status().isOk());

        Long spouseId = fixtures.createPerson(managerToken, "Spouse Member");
        mvc.perform(post("/api/v1/households/{id}/memberships", activeId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddHouseholdMemberRequest(
                                spouseId, LocalDate.of(2021, 1, 1), "  Vợ  "))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.relationshipToHead", is("Vợ")));

        mvc.perform(get("/api/v1/households")
                        .param("householdCode", "alpha")
                        .param("status", "ACTIVE")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].householdId", is((int) activeId)))
                .andExpect(jsonPath("$.items[0].householdCode", is("H-ALPHA-1")));

        mvc.perform(get("/api/v1/households")
                        .param("status", "CLOSED")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].householdId", is((int) closedId)));

        mvc.perform(get("/api/v1/households")
                        .param("page", "-1")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}", activeId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdCode", is("H-ALPHA-1")));

        mvc.perform(get("/api/v1/households/{id}/memberships", activeId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[1].relationshipToHead", is("Vợ")));

        mvc.perform(get("/api/v1/households/{id}/changes", activeId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/households")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        Long thirdHeadId = fixtures.createPerson(managerToken, "Third Head");
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-FORBID", thirdHeadId)))
                .andExpect(status().isForbidden());

        Long extraMemberId = fixtures.createPerson(managerToken, "Extra Member");
        addMember(activeId, extraMemberId, LocalDate.of(2022, 1, 1), accountantToken)
                .andExpect(status().isForbidden());
        close(activeId, fixtures.today(), accountantToken)
                .andExpect(status().isForbidden());
    }

    @Test
    void searchesHouseholdsEscapingLikeSpecialCharsAndBatchesHeadQueries() throws Exception {
        createdHouseholdId("ESC_1%A", headPersonId, LocalDate.of(2020, 1, 1));
        createdHouseholdId("ESC-11A", fixtures.createPerson(managerToken, "Wildcard decoy 1"),
                LocalDate.of(2020, 1, 1));
        createdHouseholdId("ESC\\SLASH", fixtures.createPerson(managerToken, "Slash match"),
                LocalDate.of(2020, 1, 1));
        createdHouseholdId("ESCXSLASH", fixtures.createPerson(managerToken, "Slash decoy"),
                LocalDate.of(2020, 1, 1));

        mvc.perform(get("/api/v1/households")
                        .param("householdCode", "_1%")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].householdCode", is("ESC_1%A")));

        mvc.perform(get("/api/v1/households")
                        .param("householdCode", "\\slash")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].householdCode", is("ESC\\SLASH")));

        for (int i = 1; i <= 12; i++) {
            Long batchHead = fixtures.createPerson(managerToken, "Batch head " + i);
            createdHouseholdId("BATCH-" + i, batchHead, LocalDate.of(2021, 1, 1));
        }

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previouslyEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            mvc.perform(get("/api/v1/households")
                            .param("householdCode", "BATCH-")
                            .param("status", "ACTIVE")
                            .param("size", "20")
                            .header("Authorization", "Bearer " + managerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements", is(12)))
                    .andExpect(jsonPath("$.items[0].headPersonId", notNullValue()))
                    .andExpect(jsonPath("$.items[11].headPersonId", notNullValue()));
            long statementCount = stats.getPrepareStatementCount();
            assertTrue(statementCount <= 5,
                    "Expected constant query count (auth + page + batch head lookup) for 12 ACTIVE households, got "
                            + statementCount);
        } finally {
            stats.setStatisticsEnabled(previouslyEnabled);
        }
    }

    private ResultActions cancelLeave(
            long householdId, long membershipId, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                .header("Authorization", "Bearer " + accessToken));
    }

    private ResultActions cancelTransfer(
            long householdId, long changeId, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/changes/{cid}/cancel",
                        householdId, changeId)
                .header("Authorization", "Bearer " + accessToken));
    }

    private ResultActions leave(
            long householdId, long membershipId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        householdId, membershipId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LeaveHouseholdMemberRequest(on))));
    }

    private ResultActions transfer(
            long householdId, long membershipId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new TransferHouseholdHeadRequest(membershipId, on))));
    }

    private ResultActions close(
            long householdId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/close", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CloseHouseholdRequest(on))));
    }

    private long createdHouseholdId(String code, Long personId) throws Exception {
        return createdHouseholdId(code, personId, LocalDate.of(2026, 11, 11));
    }

    private long createdHouseholdId(String code, Long personId, LocalDate validFrom)
            throws Exception {
        MvcResult result = create(code, personId, validFrom)
                .andExpect(status().isCreated()).andReturn();
        return householdIdOf(result);
    }

    private long householdIdOf(MvcResult result) throws Exception {
        long householdId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long householdsCreatedByTestCount() {
        return households.findByCreatedByAccountIdIn(List.of(managerAccountId)).size();
    }

    private ResultActions addMember(
            long householdId, Long personId, LocalDate validFrom, String accessToken)
            throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new AddHouseholdMemberRequest(personId, validFrom))));
    }

    private ResultActions create(String code, Long personId) throws Exception {
        return create(code, personId, LocalDate.of(2026, 11, 11));
    }

    private ResultActions create(
            String code, Long personId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(request(code, personId, validFrom)));
    }

    private String request(String code, Long personId) throws Exception {
        return request(code, personId, LocalDate.of(2026, 11, 11));
    }

    private String request(String code, Long personId, LocalDate validFrom) throws Exception {
        return objectMapper.writeValueAsString(
                new CreateHouseholdRequest(code, personId, validFrom));
    }
}

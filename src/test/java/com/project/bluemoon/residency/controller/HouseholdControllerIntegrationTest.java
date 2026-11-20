package com.project.bluemoon.residency.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AccountVerificationRequestRepository;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class HouseholdControllerIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository changes;
    @Autowired private HouseholdRepository households;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private AccountVerificationRequestRepository verificationRequests;
    @Autowired private UserAccountRepository accounts;
    @Autowired private PersonRepository persons;
    @Autowired private AppRoleRepository roles;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mvc;
    private String managerToken;
    private String accountantToken;
    private String userToken;
    private Long headPersonId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilter(springSecurityFilterChain).build();
        clean();

        AppRole managerRole = findOrCreateRole(RoleCode.MANAGER, "Ban quản lý");
        AppRole accountantRole = findOrCreateRole(RoleCode.ACCOUNTANT, "Kế toán");
        AppRole userRole = findOrCreateRole(RoleCode.USER, "Cư dân");
        Person managerPerson = persons.save(new Person("Manager"));
        Person accountantPerson = persons.save(new Person("Accountant"));
        Person userPerson = persons.save(new Person("User"));
        headPersonId = persons.save(new Person("Head")).getId();

        UserAccount manager = new UserAccount("residency_manager", passwordEncoder.encode("password"), AccountStatus.ACTIVE);
        manager.setPerson(managerPerson);
        manager.addRole(managerRole, null);
        accounts.save(manager);

        UserAccount accountant = new UserAccount("residency_accountant", passwordEncoder.encode("password"), AccountStatus.ACTIVE);
        accountant.setPerson(accountantPerson);
        accountant.addRole(accountantRole, null);
        accounts.save(accountant);

        UserAccount user = new UserAccount("residency_user", passwordEncoder.encode("password"), AccountStatus.ACTIVE);
        user.setPerson(userPerson);
        user.addRole(userRole, null);
        accounts.save(user);

        managerToken = login("residency_manager");
        accountantToken = login("residency_accountant");
        userToken = login("residency_user");
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        memberships.deleteAll();
        changes.deleteAll();
        households.deleteAll();
        auditLogs.deleteAll();
        refreshTokens.deleteAll();
        verificationRequests.deleteAll();
        accounts.deleteAll();
        persons.deleteAll();
    }

    @Test
    void createsHouseholdAndHeadTogether() throws Exception {
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", headPersonId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.householdId", notNullValue()))
                .andExpect(jsonPath("$.headMembershipId", notNullValue()))
                .andExpect(jsonPath("$.householdCode", is("H-001")))
                .andExpect(jsonPath("$.headPersonId", is(headPersonId.intValue())))
                .andExpect(jsonPath("$.status", is("ACTIVE")));
        assertEquals(1, households.count());
        assertEquals(1, memberships.count());
    }

    @Test
    void acceptsPastAndFutureHeadStartDates() throws Exception {
        create("H-PAST", headPersonId, LocalDate.of(2000, 1, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom", is("2000-01-01")));

        Long futureHeadId = persons.save(new Person("Future head")).getId();
        create("H-FUTURE", futureHeadId, LocalDate.of(2100, 1, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.validFrom", is("2100-01-01")));

        assertEquals(2, households.count());
        assertEquals(2, memberships.count());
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
        assertEquals(0, households.count());
    }

    @Test
    void rejectsMissingPersonWithoutCreatingHousehold() throws Exception {
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-001", Long.MAX_VALUE)))
                .andExpect(status().isNotFound());
        assertEquals(0, households.count());
    }

    @Test
    void rejectsDuplicateCodeAndOverlappingHeadMembership() throws Exception {
        create("H-001", headPersonId).andExpect(status().isCreated());
        create(" h-001 ", persons.save(new Person("Another head")).getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("HOUSEHOLD_CODE_EXISTS")));
        create("H-002", headPersonId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("PERSON_MEMBERSHIP_OVERLAP")));
        assertEquals(1, households.count());
        assertEquals(1, memberships.count());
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
        assertEquals(0, households.count());
    }

    @Test
    void managerReadsHouseholdAndPagedMembershipHistory() throws Exception {
        long householdId = createdHouseholdId(
                "H-READ", headPersonId, LocalDate.of(1990, 1, 1));
        Long pastMemberId = persons.save(new Person("Past member")).getId();
        Long futureMemberId = persons.save(new Person("Future member")).getId();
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
        Long memberId = persons.save(new Person("Member")).getId();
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
        UserAccount manager = accounts.findWithRolesByUsername("residency_manager")
                .orElseThrow();
        manager.setStatus(AccountStatus.PENDING_VERIFICATION);
        manager = accounts.saveAndFlush(manager);
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());
        addMember(householdId, memberId, LocalDate.of(2026, 11, 11), managerToken)
                .andExpect(status().isForbidden());
        manager.setStatus(AccountStatus.DISABLED);
        accounts.saveAndFlush(manager);
        mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnauthorized());
        assertEquals(1, memberships.count());
    }

    @Test
    void missingResourcesAndOverlappingMemberReturnErrorsWithoutWriting() throws Exception {
        long householdId = createdHouseholdId("H-FIRST", headPersonId);
        Long secondHeadId = persons.save(new Person("Second head")).getId();
        long secondHouseholdId = createdHouseholdId("H-SECOND", secondHeadId);
        Long memberId = persons.save(new Person("Shared member")).getId();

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
        assertEquals(3, memberships.count());
    }

    @Test
    void validatesMembershipBodyAndPageBounds() throws Exception {
        long householdId = createdHouseholdId("H-VALIDATION", headPersonId);
        Long memberId = persons.save(new Person("Boundary member")).getId();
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
        assertEquals(2, memberships.count());
    }

    @Test
    void memberCanLeaveOnPastOrFutureDateAndHistoryIsPreserved() throws Exception {
        long householdId = createdHouseholdId("H-LEAVE", headPersonId, LocalDate.of(2020, 1, 1));
        Long memberPersonId = persons.save(new Person("Leaving member")).getId();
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
        assertEquals(2, memberships.count());
        assertEquals(LocalDate.of(2100, 1, 1), memberships.findById(membershipId).orElseThrow().getValidTo());
        assertNotNull(memberships.findById(membershipId).orElseThrow().getEndedByAccountId());

        Long anotherPersonId = persons.save(new Person("Past leaver")).getId();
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
        Long nextHeadId = persons.save(new Person("Next head")).getId();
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
        assertEquals(4, memberships.count());
        assertEquals(2, memberships.findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(
                householdId, com.project.bluemoon.residency.entity.MemberRole.HEAD).size());
        assertEquals(LocalDate.of(2100, 1, 1),
                memberships.findById(memberMembershipId).orElseThrow().getValidTo());
        Long laterMemberId = persons.save(new Person("Member before scheduled transfer")).getId();
        addMember(householdId, laterMemberId, LocalDate.of(2022, 1, 1), managerToken)
                .andExpect(status().isCreated());
        close(householdId, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), managerToken)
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
        Long memberPersonId = persons.save(new Person("Member to close")).getId();
        addMember(householdId, memberPersonId, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isCreated());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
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
        close(householdId, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), userToken)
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
        Long personId = persons.save(new Person("Scheduled leaver")).getId();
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
        assertEquals(null, reopened.getValidTo());
        assertEquals(null, reopened.getEndedAt());
        mvc.perform(get("/api/v1/households/{id}/changes", householdId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].cancelledAt", notNullValue()));
        cancelLeave(householdId, memberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_NOT_SCHEDULED")));
        close(householdId, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), managerToken)
                .andExpect(status().isOk());
    }

    @Test
    void cancelsFutureTransferOnlyAfterDependentLeaveIsCancelled() throws Exception {
        long householdId = createdHouseholdId("H-CANCEL-TRANSFER", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long nextHead = persons.save(new Person("Scheduled head")).getId();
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
        long promotedId = scheduled.stream().filter(m -> m.getRole()
                == com.project.bluemoon.residency.entity.MemberRole.HEAD
                && m.getValidFrom().equals(LocalDate.of(2100, 1, 1)))
                .findFirst().orElseThrow().getId();
        long demotedId = scheduled.stream().filter(m -> m.getRole()
                == com.project.bluemoon.residency.entity.MemberRole.MEMBER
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
        assertEquals(null, memberships.findById(promotedId).orElse(null));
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
        long secondHead = persons.save(new Person("Other household head")).getId();
        long second = createdHouseholdId("H-CHANGE-SECOND", secondHead,
                LocalDate.of(2020, 1, 1));
        long memberPerson = persons.save(new Person("Scheduled leaver")).getId();
        MvcResult added = addMember(first, memberPerson, LocalDate.of(2021, 1, 1), managerToken)
                .andExpect(status().isCreated()).andReturn();
        long membershipId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, membershipId, LocalDate.of(2100, 1, 1), managerToken)
                .andExpect(status().isOk());
        long leaveChangeId = changes.findAll().getFirst().getId();

        cancelTransfer(second, leaveChangeId, managerToken)
                .andExpect(status().isNotFound());
        cancelTransfer(first, leaveChangeId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_NOT_SCHEDULED")));
        assertEquals(null, changes.findById(leaveChangeId).orElseThrow().getCancelledAt());
    }

    @Test
    void rejectsCancellationAfterEffectiveDateOrWhenAnotherMembershipDependsOnLeave()
            throws Exception {
        long first = createdHouseholdId("H-CANCEL-BOUND-A", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long leaver = persons.save(new Person("Past leaver")).getId();
        MvcResult added = addMember(first, leaver,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long memberId = objectMapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, memberId, LocalDate.of(2022, 1, 1), managerToken).andExpect(status().isOk());
        cancelLeave(first, memberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_ALREADY_EFFECTIVE")));

        Long secondHead = persons.save(new Person("Other head")).getId();
        long second = createdHouseholdId("H-CANCEL-BOUND-B", secondHead,
                LocalDate.of(2020, 1, 1));
        Long futureLeaver = persons.save(new Person("Future leaver")).getId();
        MvcResult futureAdded = addMember(first, futureLeaver,
                LocalDate.of(2021, 1, 1), managerToken).andExpect(status().isCreated()).andReturn();
        long futureMemberId = objectMapper.readTree(futureAdded.getResponse().getContentAsString())
                .path("membershipId").asLong();
        leave(first, futureMemberId, LocalDate.of(2100, 1, 1), managerToken).andExpect(status().isOk());
        addMember(second, futureLeaver, LocalDate.of(2101, 1, 1), managerToken)
                .andExpect(status().isCreated());
        cancelLeave(first, futureMemberId, managerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_CONFLICTS_MEMBERSHIP")));
    }

    @Test
    void chainedFutureHeadTransfersMustBeCancelledInReverseOrder() throws Exception {
        long householdId = createdHouseholdId("H-CHAIN", headPersonId,
                LocalDate.of(2020, 1, 1));
        Long nextHead = persons.save(new Person("Chain next head")).getId();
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
        long firstDemotedId = firstSchedule.stream().filter(m -> m.getRole()
                == com.project.bluemoon.residency.entity.MemberRole.MEMBER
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
        Long secondHeadId = persons.save(new Person("Second Head")).getId();
        long closedId = createdHouseholdId("H-BETA-2", secondHeadId, LocalDate.of(2020, 1, 1));
        close(closedId, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), managerToken)
                .andExpect(status().isOk());

        Long spouseId = persons.save(new Person("Spouse Member")).getId();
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

        Long thirdHeadId = persons.save(new Person("Third Head")).getId();
        mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("H-FORBID", thirdHeadId)))
                .andExpect(status().isForbidden());

        Long extraMemberId = persons.save(new Person("Extra Member")).getId();
        addMember(activeId, extraMemberId, LocalDate.of(2022, 1, 1), accountantToken)
                .andExpect(status().isForbidden());
        close(activeId, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")), accountantToken)
                .andExpect(status().isForbidden());
    }

    private org.springframework.test.web.servlet.ResultActions cancelLeave(
            long householdId, long membershipId, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                .header("Authorization", "Bearer " + accessToken));
    }

    private org.springframework.test.web.servlet.ResultActions cancelTransfer(
            long householdId, long changeId, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/changes/{cid}/cancel",
                        householdId, changeId)
                .header("Authorization", "Bearer " + accessToken));
    }

    private org.springframework.test.web.servlet.ResultActions leave(
            long householdId, long membershipId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        householdId, membershipId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LeaveHouseholdMemberRequest(on))));
    }

    private org.springframework.test.web.servlet.ResultActions transfer(
            long householdId, long membershipId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new TransferHouseholdHeadRequest(membershipId, on))));
    }

    private org.springframework.test.web.servlet.ResultActions close(
            long householdId, LocalDate on, String accessToken) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/close", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CloseHouseholdRequest(on))));
    }

    private long createdHouseholdId(String code, Long personId) throws Exception {
        return createdHouseholdId(code, personId, LocalDate.of(2026, 11, 11));
    }

    private long createdHouseholdId(String code, Long personId, LocalDate validFrom)
            throws Exception {
        MvcResult result = create(code, personId, validFrom)
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
    }

    private org.springframework.test.web.servlet.ResultActions addMember(
            long householdId, Long personId, LocalDate validFrom, String accessToken)
            throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new AddHouseholdMemberRequest(personId, validFrom))));
    }

    private org.springframework.test.web.servlet.ResultActions create(String code, Long personId) throws Exception {
        return create(code, personId, LocalDate.of(2026, 11, 11));
    }

    private org.springframework.test.web.servlet.ResultActions create(
            String code, Long personId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(request(code, personId, validFrom)));
    }

    private String request(String code, Long personId) throws Exception {
        return request(code, personId, LocalDate.of(2026, 11, 11));
    }

    private String request(String code, Long personId, LocalDate validFrom) throws Exception {
        return objectMapper.writeValueAsString(
                new CreateHouseholdRequest(code, personId, validFrom));
    }

    private String login(String username) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(username, "password"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private AppRole findOrCreateRole(RoleCode code, String name) {
        return roles.findByRoleCode(code)
                .orElseGet(() -> roles.save(new AppRole(code, name)));
    }
}

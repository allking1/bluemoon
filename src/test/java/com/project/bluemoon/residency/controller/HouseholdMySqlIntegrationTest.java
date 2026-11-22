package com.project.bluemoon.residency.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
class HouseholdMySqlIntegrationTest {

    private static final LocalDate START_DATE = LocalDate.of(2026, 11, 11);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository changes;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private ResidencyLockRepository residencyLocks;

    private final List<String> householdCodes = new ArrayList<>();
    private ResidencyTestFixtures fixtures;
    private Long managerAccountId;
    private Long headPersonId;
    private String token;
    private String codePrefix;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, changes, occupancies, occupancyChanges, residencyLocks);
        codePrefix = "BM8-" + fixtures.suffix().substring(0, 8);
        var manager = fixtures.createActiveAccount("MANAGER", "bm008");
        managerAccountId = manager.accountId();
        token = manager.token();
        headPersonId = fixtures.createPerson(token, "BM-008 head " + fixtures.suffix());
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void createsHouseholdAndHeadThroughJwtOnMySql() throws Exception {
        String code = code("CREATE");
        MvcResult result = create(code, headPersonId);

        assertEquals(201, result.getResponse().getStatus());
        var body = mapper.readTree(result.getResponse().getContentAsString());
        long householdId = body.path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        long membershipId = body.path("headMembershipId").asLong();
        var household = households.findById(householdId).orElseThrow();
        var head = memberships.findById(membershipId).orElseThrow();
        assertEquals(code, household.getCode());
        assertEquals(managerAccountId, household.getCreatedByAccountId());
        assertEquals(headPersonId, head.getPersonId());
        assertEquals(MemberRole.HEAD, head.getRole());
        assertEquals(START_DATE, head.getValidFrom());
        assertEquals(managerAccountId, head.getRecordedByAccountId());
        assertNotNull(head.getRecordedAt());
    }

    @Test
    void rejectsCaseInsensitiveCodeAndOpenMembershipWithoutExtraHousehold() throws Exception {
        String firstCode = code("FIRST");
        String otherCode = code("OTHER");
        assertEquals(201, create(firstCode, headPersonId).getResponse().getStatus());

        Long otherPersonId = newPerson("BM-008 other head");
        MvcResult duplicateCode = create(" " + firstCode.toLowerCase() + " ", otherPersonId);
        assertEquals(409, duplicateCode.getResponse().getStatus());
        assertEquals("HOUSEHOLD_CODE_EXISTS", errorCode(duplicateCode));

        MvcResult overlappingPerson = create(otherCode, headPersonId);
        assertEquals(409, overlappingPerson.getResponse().getStatus());
        assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(overlappingPerson));
        assertFalse(households.existsByCodeIgnoreCase(otherCode));
        assertEquals(1, memberships.findAll().stream()
                .filter(membership -> headPersonId.equals(membership.getPersonId()))
                .count());
    }

    @Test
    void addsMemberOnMySqlAndRejectsSecondOpenHouseholdMembership() throws Exception {
        long firstHouseholdId = householdId(create(code("MEMBERS-A"), headPersonId));
        Long secondHeadId = newPerson("BM-008 second head");
        long secondHouseholdId = householdId(create(code("MEMBERS-B"), secondHeadId));
        Long memberId = newPerson("BM-008 member");

        MvcResult added = addMember(firstHouseholdId, memberId, LocalDate.of(2100, 1, 1));
        assertEquals(201, added.getResponse().getStatus());
        long membershipId = mapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        var stored = memberships.findById(membershipId).orElseThrow();
        assertEquals(MemberRole.MEMBER, stored.getRole());
        assertEquals(memberId, stored.getPersonId());
        assertEquals(LocalDate.of(2100, 1, 1), stored.getValidFrom());
        MvcResult history = mvc.perform(get("/api/v1/households/{id}/memberships", firstHouseholdId)
                        .param("page", "0").param("size", "10")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, history.getResponse().getStatus());
        assertEquals(2, mapper.readTree(history.getResponse().getContentAsString())
                .path("totalElements").asInt());

        MvcResult overlapping = addMember(secondHouseholdId, memberId, START_DATE);
        assertEquals(409, overlapping.getResponse().getStatus());
        assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(overlapping));
        assertEquals(1, memberships.findAll().stream()
                .filter(membership -> memberId.equals(membership.getPersonId()))
                .count());
    }

    @Test
    void concurrentCreatesForSameHeadKeepOnlyOneHousehold() throws Exception {
        String firstCode = code("RACE-A");
        String secondCode = code("RACE-B");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var workers = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> first = workers.submit(() -> createTogether(firstCode, ready, start));
            Future<MvcResult> second = workers.submit(() -> createTogether(secondCode, ready, start));
            if (!ready.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Requests did not become ready");
            }
            start.countDown();
            List<Integer> statuses = List.of(
                    first.get(30, TimeUnit.SECONDS).getResponse().getStatus(),
                    second.get(30, TimeUnit.SECONDS).getResponse().getStatus());
            assertEquals(List.of(201, 409), statuses.stream().sorted().toList());
        }

        assertEquals(1, households.findAll().stream()
                .filter(household -> householdCodes.contains(household.getCode()))
                .count());
        assertEquals(1, memberships.findAll().stream()
                .filter(membership -> headPersonId.equals(membership.getPersonId()))
                .count());
    }

    @Test
    void transfersHeadAndClosesHouseholdWithAuditOnMySql() throws Exception {
        LocalDate startDate = LocalDate.of(2020, 1, 1);
        long householdId = householdId(create(code("LIFECYCLE"), headPersonId, startDate));
        Long nextHeadId = newPerson("BM-008 next head");
        long nextHeadMembershipId = mapper.readTree(addMember(
                householdId, nextHeadId, startDate.plusDays(1))
                .getResponse().getContentAsString()).path("membershipId").asLong();
        LocalDate transferDate = startDate.plusDays(2);
        MvcResult transfer = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferHouseholdHeadRequest(
                                nextHeadMembershipId, transferDate))))
                .andReturn();
        assertEquals(200, transfer.getResponse().getStatus());
        assertEquals("HEAD_TRANSFER", mapper.readTree(transfer.getResponse().getContentAsString())
                .path("type").asText());
        long changeId = mapper.readTree(transfer.getResponse().getContentAsString())
                .path("changeId").asLong();
        assertTrue(changeId > 0);
        MvcResult householdAfterTransfer = mvc.perform(get("/api/v1/households/{id}", householdId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(nextHeadId, mapper.readTree(householdAfterTransfer.getResponse().getContentAsString())
                .path("headPersonId").asLong());
        assertEquals(4, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        var ended = memberships.findById(nextHeadMembershipId).orElseThrow();
        assertEquals(managerAccountId, ended.getEndedByAccountId());
        assertNotNull(ended.getEndedAt());

        long oldHeadAsMemberId = memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                .stream().filter(m -> headPersonId.equals(m.getPersonId())
                        && m.getRole() == MemberRole.MEMBER).findFirst().orElseThrow().getId();
        MvcResult leave = mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        householdId, oldHeadAsMemberId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(
                                transferDate.plusDays(1)))))
                .andReturn();
        assertEquals(200, leave.getResponse().getStatus());
        assertEquals(transferDate.plusDays(1),
                memberships.findById(oldHeadAsMemberId).orElseThrow().getValidTo());

        LocalDate closedOn = fixtures.today();
        MvcResult close = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(closedOn))))
                .andReturn();
        assertEquals(200, close.getResponse().getStatus());
        var household = households.findById(householdId).orElseThrow();
        assertEquals(closedOn, household.getClosedOn());
        assertEquals(managerAccountId, household.getClosedByAccountId());
        assertNotNull(household.getClosedAt());
        assertFalse(memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                .stream().anyMatch(m -> m.getValidTo() == null));
    }

    @Test
    void cancelsFutureLeaveAndTransferOnMySqlWithoutLosingAudit() throws Exception {
        LocalDate start = LocalDate.of(2020, 1, 1);
        long householdId = householdId(create(code("CANCEL"), headPersonId, start));
        Long nextHeadId = newPerson("BM-008 cancellable head");
        long memberId = mapper.readTree(addMember(householdId, nextHeadId,
                start.plusDays(1)).getResponse().getContentAsString())
                .path("membershipId").asLong();
        MvcResult leave = mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        householdId, memberId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(
                                LocalDate.of(2100, 1, 1)))))
                .andReturn();
        assertEquals(200, leave.getResponse().getStatus());
        MvcResult cancelLeave = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, memberId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelLeave.getResponse().getStatus());
        assertEquals(managerAccountId, mapper.readTree(cancelLeave.getResponse().getContentAsString())
                .path("cancelledByAccountId").asLong());
        assertNull(memberships.findById(memberId).orElseThrow().getValidTo());

        MvcResult transfer = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferHouseholdHeadRequest(
                                memberId, LocalDate.of(2100, 1, 1)))))
                .andReturn();
        assertEquals(200, transfer.getResponse().getStatus());
        long changeId = mapper.readTree(transfer.getResponse().getContentAsString())
                .path("changeId").asLong();
        assertTrue(changeId > 0);
        MvcResult cancelTransfer = mvc.perform(post(
                        "/api/v1/households/{id}/changes/{cid}/cancel",
                        householdId, changeId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelTransfer.getResponse().getStatus());
        assertEquals(changeId, mapper.readTree(cancelTransfer.getResponse().getContentAsString())
                .path("changeId").asLong());
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(2, changes.findAllByHousehold_CodeIn(
                List.of(households.findById(householdId).orElseThrow().getCode())).size());
        MvcResult close = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(fixtures.today()))))
                .andReturn();
        assertEquals(200, close.getResponse().getStatus());
    }

    @Test
    void concurrentCancellationAndOtherHouseholdJoinCannotOverlapPerson() throws Exception {
        LocalDate start = LocalDate.of(2020, 1, 1);
        long firstHouseholdId = householdId(create(code("RACE-CANCEL-A"), headPersonId, start));
        Long secondHead = newPerson("BM-008 race other head");
        long secondHouseholdId = householdId(create(code("RACE-CANCEL-B"), secondHead, start));
        Long memberPerson = newPerson("BM-008 race member");
        long membershipId = mapper.readTree(addMember(firstHouseholdId, memberPerson,
                start.plusDays(1)).getResponse().getContentAsString())
                .path("membershipId").asLong();
        MvcResult leave = mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        firstHouseholdId, membershipId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(
                                LocalDate.of(2100, 1, 1)))))
                .andReturn();
        assertEquals(200, leave.getResponse().getStatus());
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startBoth = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> cancel = workers.submit(() -> {
                ready.countDown();
                if (!startBoth.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Cancellation did not start");
                }
                return mvc.perform(post(
                                "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                                firstHouseholdId, membershipId)
                                .header("Authorization", "Bearer " + token))
                        .andReturn();
            });
            Future<MvcResult> join = workers.submit(() -> {
                ready.countDown();
                if (!startBoth.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Join did not start");
                }
                return addMember(secondHouseholdId, memberPerson, LocalDate.of(2101, 1, 1));
            });
            if (!ready.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Requests did not become ready");
            }
            startBoth.countDown();
            List<MvcResult> results = List.of(
                    cancel.get(30, TimeUnit.SECONDS),
                    join.get(30, TimeUnit.SECONDS));
            List<Integer> statuses = results.stream()
                    .map(result -> result.getResponse().getStatus())
                    .toList();
            assertEquals(1, statuses.stream().filter(status -> status == 409).count());
            assertEquals(1, statuses.stream().filter(status -> status == 200 || status == 201).count());
            MvcResult conflict = results.stream()
                    .filter(result -> result.getResponse().getStatus() == 409)
                    .findFirst().orElseThrow();
            var conflictJson = mapper.readTree(conflict.getResponse().getContentAsString());
            assertTrue(Set.of("CANCELLATION_CONFLICTS_MEMBERSHIP", "PERSON_MEMBERSHIP_OVERLAP", "HOUSEHOLD_CONSTRAINT")
                    .contains(conflictJson.path("errorCode").asText()));
            assertFalse(conflictJson.path("detail").asText().isBlank());
        }
        var personMemberships = memberships.findAll().stream()
                .filter(m -> memberPerson.equals(m.getPersonId())).toList();
        assertEquals(1, personMemberships.stream().filter(m -> m.getValidTo() == null).count());
    }

    private MvcResult createTogether(String code, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Requests did not start together");
        }
        return create(code, headPersonId);
    }

    private MvcResult create(String householdCode, Long personId) throws Exception {
        return create(householdCode, personId, START_DATE);
    }

    private MvcResult create(String householdCode, Long personId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                householdCode, personId, validFrom))))
                .andReturn();
        if (result.getResponse().getStatus() == 201) {
            fixtures.trackHousehold(mapper.readTree(result.getResponse().getContentAsString())
                    .path("householdId").asLong());
        }
        return result;
    }

    private MvcResult addMember(long householdId, Long personId, LocalDate validFrom)
            throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(
                                personId, validFrom))))
                .andReturn();
    }

    private long householdId(MvcResult result) throws Exception {
        assertEquals(201, result.getResponse().getStatus());
        long id = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(id);
        return id;
    }

    private Long newPerson(String name) throws Exception {
        return fixtures.createPerson(token, name);
    }

    private String code(String suffix) {
        String code = codePrefix + "-" + suffix;
        householdCodes.add(code);
        return code;
    }

    private String errorCode(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString())
                .path("errorCode").asText();
    }
}

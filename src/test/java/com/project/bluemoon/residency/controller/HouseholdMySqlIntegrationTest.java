package com.project.bluemoon.residency.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.identity.service.AuthService;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:${TEST_DB_PORT:3306}/bluemoon_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true}",
        "spring.datasource.username=${TEST_DB_USERNAME:${SPRING_DATASOURCE_USERNAME:root}}",
        "spring.datasource.password=${TEST_DB_PASSWORD:${SPRING_DATASOURCE_PASSWORD:}}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HouseholdMySqlIntegrationTest {

    private static final LocalDate START_DATE = LocalDate.of(2026, 11, 11);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private PersonRepository persons;
    @Autowired private UserAccountRepository accounts;
    @Autowired private AppRoleRepository roles;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository changes;
    @Autowired private AuthService authService;
    @Autowired private PasswordEncoder passwordEncoder;

    private final List<Long> personIds = new ArrayList<>();
    private final List<String> householdCodes = new ArrayList<>();
    private Long managerAccountId;
    private Long headPersonId;
    private String token;
    private String codePrefix;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        codePrefix = "BM8-" + suffix.substring(0, 8);
        Long managerPersonId = newPerson("BM-008 manager " + suffix);
        headPersonId = newPerson("BM-008 head " + suffix);
        String password = UUID.randomUUID().toString();
        UserAccount manager = new UserAccount("bm008_" + suffix,
                passwordEncoder.encode(password), AccountStatus.ACTIVE);
        manager.setPerson(persons.findById(managerPersonId).orElseThrow());
        manager.addRole(roles.findByRoleCode(RoleCode.MANAGER).orElseThrow(), null);
        managerAccountId = accounts.saveAndFlush(manager).getId();
        token = authService.login(new LoginRequest(manager.getUsername(), password), null)
                .getAccessToken();
    }

    @AfterEach
    void tearDown() {
        Set<Long> testPersonIds = Set.copyOf(personIds);
        List<Long> membershipIds = memberships.findAll().stream()
                .filter(membership -> testPersonIds.contains(membership.getPersonId()))
                .map(HouseholdMembership::getId)
                .toList();
        memberships.deleteAllByIdInBatch(membershipIds);
        changes.deleteAllByIdInBatch(changes.findAllByHousehold_CodeIn(householdCodes).stream()
                .map(change -> change.getId()).toList());
        households.deleteAllByIdInBatch(households.findAll().stream()
                .filter(household -> householdCodes.contains(household.getCode()))
                .map(household -> household.getId())
                .toList());
        if (managerAccountId != null) {
            auditLogs.deleteAllByIdInBatch(auditLogs
                    .findByActorAccountIdOrderByOccurredAtDesc(
                            managerAccountId, Pageable.unpaged())
                    .stream().map(auditLog -> auditLog.getId()).toList());
            refreshTokens.deleteAllByIdInBatch(refreshTokens.findAll().stream()
                    .filter(refreshToken -> managerAccountId.equals(
                            refreshToken.getAccount().getId()))
                    .map(refreshToken -> refreshToken.getId())
                    .toList());
            accounts.deleteById(managerAccountId);
        }
        persons.deleteAllById(personIds);
    }

    @Test
    void createsHouseholdAndHeadThroughJwtOnMySql() throws Exception {
        String code = code("CREATE");
        MvcResult result = create(code, headPersonId);

        assertEquals(201, result.getResponse().getStatus());
        var body = mapper.readTree(result.getResponse().getContentAsString());
        long householdId = body.path("householdId").asLong();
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
        assertEquals(nextHeadId, mapper.readTree(transfer.getResponse().getContentAsString())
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

        LocalDate closedOn = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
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
        assertEquals(null, memberships.findById(memberId).orElseThrow().getValidTo());

        MvcResult transfer = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferHouseholdHeadRequest(
                                memberId, LocalDate.of(2100, 1, 1)))))
                .andReturn();
        assertEquals(200, transfer.getResponse().getStatus());
        long promotedId = memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                .stream().filter(m -> m.getRole() == MemberRole.HEAD
                        && m.getValidFrom().equals(LocalDate.of(2100, 1, 1)))
                .findFirst().orElseThrow().getId();
        MvcResult cancelTransfer = mvc.perform(post(
                        "/api/v1/households/{id}/head-transfers/{mid}/cancel",
                        householdId, promotedId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelTransfer.getResponse().getStatus());
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(2, changes.findAllByHousehold_CodeIn(
                List.of(households.findById(householdId).orElseThrow().getCode())).size());
        MvcResult close = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(
                                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))))))
                .andReturn();
        assertEquals(200, close.getResponse().getStatus());
    }

    @Test
    void cancelsLegacyV7SchedulesWhenOriginalAuditMetadataExists() throws Exception {
        LocalDate start = LocalDate.of(2020, 1, 1);
        long householdId = householdId(create(code("LEGACY"), headPersonId, start));
        Long memberPersonId = newPerson("BM-008 legacy scheduled member");
        long memberId = mapper.readTree(addMember(householdId, memberPersonId,
                start.plusDays(1)).getResponse().getContentAsString())
                .path("membershipId").asLong();
        var member = memberships.findById(memberId).orElseThrow();
        member.end(LocalDate.of(2100, 1, 1), managerAccountId, Instant.now());
        memberships.saveAndFlush(member);
        MvcResult cancelLeave = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, memberId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelLeave.getResponse().getStatus());
        assertEquals(null, memberships.findById(memberId).orElseThrow().getValidTo());

        var oldHead = memberships.findByHousehold_IdAndRoleAndValidToIsNull(
                householdId, MemberRole.HEAD).orElseThrow();
        member = memberships.findById(memberId).orElseThrow();
        LocalDate on = LocalDate.of(2100, 1, 1);
        Instant recordedAt = Instant.now();
        oldHead.end(on, managerAccountId, recordedAt);
        member.end(on, managerAccountId, recordedAt);
        memberships.saveAndFlush(oldHead);
        memberships.saveAndFlush(member);
        var household = households.findById(householdId).orElseThrow();
        long promotedId = memberships.saveAndFlush(HouseholdMembership.createHead(
                household, memberPersonId, on, managerAccountId, recordedAt)).getId();
        memberships.saveAndFlush(HouseholdMembership.createMember(
                household, headPersonId, on, managerAccountId, recordedAt));

        MvcResult cancelTransfer = mvc.perform(post(
                        "/api/v1/households/{id}/head-transfers/{mid}/cancel",
                        householdId, promotedId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelTransfer.getResponse().getStatus());
        assertEquals(2, memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId).size());
        assertEquals(2, changes.findAllByHousehold_CodeIn(List.of(household.getCode())).size());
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
            List<Integer> statuses = List.of(
                    cancel.get(30, TimeUnit.SECONDS).getResponse().getStatus(),
                    join.get(30, TimeUnit.SECONDS).getResponse().getStatus());
            assertEquals(1, statuses.stream().filter(status -> status == 409).count());
            assertEquals(1, statuses.stream().filter(status -> status == 200 || status == 201).count());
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
        return mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                householdCode, personId, validFrom))))
                .andReturn();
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
        return mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
    }

    private Long newPerson(String name) {
        Long id = persons.saveAndFlush(new Person(name)).getId();
        personIds.add(id);
        return id;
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

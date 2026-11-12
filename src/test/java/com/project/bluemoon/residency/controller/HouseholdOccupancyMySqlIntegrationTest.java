package com.project.bluemoon.residency.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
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
class HouseholdOccupancyMySqlIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private AuthService authService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PersonRepository persons;
    @Autowired private UserAccountRepository accounts;
    @Autowired private AppRoleRepository roles;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private UnitRepository units;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository changes;

    private final List<Long> personIds = new ArrayList<>();
    private final List<Long> householdIds = new ArrayList<>();
    private final List<Long> unitIds = new ArrayList<>();
    private Long managerId;
    private String token;
    private String suffix;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().replace("-", "");
        Person managerPerson = persons.save(new Person("BM-009 manager " + suffix));
        personIds.add(managerPerson.getId());
        String password = UUID.randomUUID().toString();
        UserAccount account = new UserAccount("bm009_" + suffix,
                passwordEncoder.encode(password), AccountStatus.ACTIVE);
        account.setPerson(managerPerson);
        account.addRole(roles.findByRoleCode(RoleCode.MANAGER).orElseThrow(), null);
        managerId = accounts.saveAndFlush(account).getId();
        token = authService.login(new LoginRequest(account.getUsername(), password), null)
                .getAccessToken();
    }

    @AfterEach
    void tearDown() {
        for (Long householdId : householdIds) {
            occupancies.findAll().stream()
                    .filter(o -> o.getHousehold().getId().equals(householdId))
                    .forEach(occupancies::delete);
        }
        occupancies.flush();
        for (Long householdId : householdIds) {
            changes.findByHousehold_Id(householdId, Pageable.unpaged())
                    .forEach(changes::delete);
            memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId)
                    .forEach(memberships::delete);
        }
        changes.flush();
        memberships.flush();
        householdIds.forEach(households::deleteById);
        unitIds.forEach(units::deleteById);
        auditLogs.deleteAllByIdInBatch(auditLogs.findByActorAccountIdOrderByOccurredAtDesc(
                managerId, Pageable.unpaged()).stream().map(log -> log.getId()).toList());
        refreshTokens.deleteAllByIdInBatch(refreshTokens.findAll().stream()
                .filter(refresh -> managerId.equals(refresh.getAccount().getId()))
                .map(refresh -> refresh.getId()).toList());
        accounts.deleteById(managerId);
        persons.deleteAllById(personIds);
    }

    @Test
    void transferAndCancelFutureChangesOnMySql() throws Exception {
        long household = newHousehold("A");
        long unitA = newUnit("A");
        long unitB = newUnit("B");
        MvcResult first = moveIn(household, unitA, LocalDate.of(2020, 1, 1));
        assertEquals(201, first.getResponse().getStatus());
        long sourceId = id(first, "occupancyId");

        MvcResult transfer = mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", household)
                        .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferOccupancyRequest(
                                unitB, LocalDate.of(2100, 1, 1)))))
                .andReturn();
        assertEquals(200, transfer.getResponse().getStatus());
        long targetId = id(transfer, "occupancyId");
        long transferChangeId = occupancies.findById(targetId).orElseThrow().getOriginChangeId();
        assertEquals(200, cancel(household, transferChangeId).getResponse().getStatus());
        assertFalse(occupancies.findById(targetId).isPresent());
        assertNull(occupancies.findById(sourceId).orElseThrow().getValidTo());

        MvcResult leave = mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave",
                        household, sourceId).header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(
                                LocalDate.of(2100, 2, 1)))))
                .andReturn();
        assertEquals(200, leave.getResponse().getStatus());
        long leaveChangeId = occupancies.findById(sourceId).orElseThrow().getEndedByChangeId();
        assertEquals(200, cancel(household, leaveChangeId).getResponse().getStatus());
        assertNull(occupancies.findById(sourceId).orElseThrow().getValidTo());
        MvcResult history = mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("effectiveOn", "2100-02-01").header("Authorization", bearer()))
                .andReturn();
        assertEquals(200, history.getResponse().getStatus());
        assertEquals(1, mapper.readTree(history.getResponse().getContentAsString())
                .path("totalElements").asInt());
    }

    @Test
    void concurrentHouseholdsCannotClaimSameUnit() throws Exception {
        long firstHousehold = newHousehold("C");
        long secondHousehold = newHousehold("D");
        long unit = newUnit("C");
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> claimAfter(start, firstHousehold, unit));
            Future<Integer> second = executor.submit(() -> claimAfter(start, secondHousehold, unit));
            start.countDown();
            List<Integer> statuses = List.of(first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS));
            assertEquals(1, statuses.stream().filter(status -> status == 201).count());
            assertEquals(1, statuses.stream().filter(status -> status == 409).count());
        }
        assertEquals(1, occupancies.findAll().stream()
                .filter(o -> o.getUnitId().equals(unit)).count());
    }

    @Test
    void concurrentUnitsCannotBecomeTwoHomesForOneHousehold() throws Exception {
        long household = newHousehold("E");
        long firstUnit = newUnit("D");
        long secondUnit = newUnit("E");
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> claimAfter(start, household, firstUnit));
            Future<Integer> second = executor.submit(() -> claimAfter(start, household, secondUnit));
            start.countDown();
            List<Integer> statuses = List.of(first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS));
            assertEquals(1, statuses.stream().filter(status -> status == 201).count());
            assertEquals(1, statuses.stream().filter(status -> status == 409).count());
        }
        assertEquals(1, occupancies.findAll().stream()
                .filter(o -> o.getHousehold().getId().equals(household)).count());
    }

    private int claimAfter(CountDownLatch start, long household, long unit) throws Exception {
        start.await(20, TimeUnit.SECONDS);
        return moveIn(household, unit, LocalDate.of(2020, 1, 1)).getResponse().getStatus();
    }

    private MvcResult moveIn(long household, long unit, LocalDate on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(unit, on))))
                .andReturn();
    }

    private MvcResult cancel(long household, long changeId) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                household, changeId).header("Authorization", bearer())).andReturn();
    }

    private long newHousehold(String code) {
        Person head = persons.save(new Person("BM-009 head " + code + suffix));
        personIds.add(head.getId());
        Household household = households.saveAndFlush(Household.create(
                "BM9-" + code + suffix.substring(0, 8), managerId, Instant.now()));
        householdIds.add(household.getId());
        memberships.saveAndFlush(HouseholdMembership.createHead(household, head.getId(),
                LocalDate.of(2020, 1, 1), managerId, Instant.now()));
        return household.getId();
    }

    private long newUnit(String code) {
        UnitEntity unit = new UnitEntity("BM9-" + code + suffix.substring(0, 8),
                (short) 1, UnitType.APARTMENT, new BigDecimal("70.00"), managerId, Instant.now());
        unit.activate(Instant.now());
        long id = units.saveAndFlush(unit).getId();
        unitIds.add(id);
        return id;
    }

    private long id(MvcResult result, String field) throws Exception {
        long value = mapper.readTree(result.getResponse().getContentAsString()).path(field).asLong();
        assertTrue(value > 0);
        return value;
    }

    private String bearer() { return "Bearer " + token; }
}

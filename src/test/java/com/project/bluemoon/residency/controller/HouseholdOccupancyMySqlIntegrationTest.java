package com.project.bluemoon.residency.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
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
class HouseholdOccupancyMySqlIntegrationTest {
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
    @Autowired private HouseholdOccupancyChangeRepository changes;
    @Autowired private ResidencyLockRepository residencyLocks;

    private ResidencyTestFixtures fixtures;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, changes, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "bm009").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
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

    private long newHousehold(String code) throws Exception {
        long headPersonId = fixtures.createPerson(token, "BM-009 head " + code + fixtures.suffix());
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                "BM9-" + code + fixtures.suffix().substring(0, 8),
                                headPersonId,
                                LocalDate.of(2020, 1, 1)))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus());
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long newUnit(String code) throws Exception {
        return fixtures.createUnit(token, "BM9-" + code + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT, true);
    }

    private long id(MvcResult result, String field) throws Exception {
        long value = mapper.readTree(result.getResponse().getContentAsString()).path(field).asLong();
        assertTrue(value > 0);
        return value;
    }

    private String bearer() { return "Bearer " + token; }
}

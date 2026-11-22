package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.entity.ResidencyLockId;
import com.project.bluemoon.residency.entity.ResidencyLockType;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.time.LocalDate;
import javax.sql.DataSource;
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

@SpringBootTest(properties = {
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.connection-timeout=1000"
})
@AutoConfigureMockMvc
class ResidencyLockSingleConnectionMySqlIntegrationTest {

    @Autowired private DataSource dataSource;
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
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertEquals(1, hikari.getMaximumPoolSize());
        assertEquals(1000L, hikari.getConnectionTimeout());

        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "oneconn").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void residencyWriteWorkflowCompletesWithSingleConnectionPoolForNewAndExistingLockRows() throws Exception {
        long headId = fixtures.createPerson(token, "Single Conn Head");
        long memberId = fixtures.createPerson(token, "Single Conn Member");
        long unitA = fixtures.createUnit(token, "SC1-" + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT, true);
        long unitB = fixtures.createUnit(token, "SC2-" + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT, true);

        // First create + moveIn exercise new residency_lock rows on a 1-connection pool.
        MvcResult createdHousehold = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                "HH-SC-" + fixtures.suffix().substring(0, 6),
                                headId,
                                LocalDate.of(2025, 1, 1)))))
                .andReturn();
        assertEquals(201, createdHousehold.getResponse().getStatus());
        long householdId = mapper.readTree(createdHousehold.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);

        MvcResult addedMember = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(
                                memberId, LocalDate.of(2025, 2, 1)))))
                .andReturn();
        assertEquals(201, addedMember.getResponse().getStatus());
        long membershipId = mapper.readTree(addedMember.getResponse().getContentAsString())
                .path("membershipId").asLong();

        LocalDate futureLeave = fixtures.today().plusDays(30);
        MvcResult leftMember = mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave",
                        householdId, membershipId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(futureLeave))))
                .andReturn();
        assertEquals(200, leftMember.getResponse().getStatus());

        // cancelLeave exercises an already-existing PERSON row in residency_lock.
        MvcResult cancelledLeave = mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelledLeave.getResponse().getStatus());

        MvcResult movedIn = mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(
                                unitA, LocalDate.of(2025, 3, 1)))))
                .andReturn();
        assertEquals(201, movedIn.getResponse().getStatus());

        LocalDate futureTransfer = fixtures.today().plusDays(45);
        MvcResult transferred = mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferOccupancyRequest(
                                unitB, futureTransfer))))
                .andReturn();
        assertEquals(200, transferred.getResponse().getStatus());
        long transferTargetId = mapper.readTree(transferred.getResponse().getContentAsString())
                .path("occupancyId").asLong();
        long transferChangeId = occupancies.findById(transferTargetId).orElseThrow().getOriginChangeId();

        // cancelTransfer exercises an already-existing UNIT row (unitA) in residency_lock.
        MvcResult cancelledTransfer = mvc.perform(post("/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                        householdId, transferChangeId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, cancelledTransfer.getResponse().getStatus());

        // Second write against an existing UNIT lock row (leave + moveIn unitA again).
        long restoredSourceId = occupancies.findByHousehold_IdAndValidToIsNull(householdId).orElseThrow().getId();
        MvcResult leftOccupancy = mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave",
                        householdId, restoredSourceId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(LocalDate.of(2026, 1, 1)))))
                .andReturn();
        assertEquals(200, leftOccupancy.getResponse().getStatus());

        MvcResult movedInAgain = mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(
                                unitA, LocalDate.of(2026, 2, 1)))))
                .andReturn();
        assertEquals(201, movedInAgain.getResponse().getStatus());

        assertTrue(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.PERSON, headId)));
        assertTrue(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.PERSON, memberId)));
        assertTrue(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.UNIT, unitA)));
        assertTrue(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.UNIT, unitB)));
    }
}

package com.project.bluemoon.residency.controller;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import jakarta.persistence.EntityManager;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class ResidencyCancellationDbErrorIntegrationTest {

    private static final String GENERIC_INTEGRITY_DETAIL =
            "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc toàn vẹn dữ liệu";
    private static final String MEMBERSHIP_OVERLAP_DETAIL =
            "Person already has another membership overlapping the restored period";
    private static final String OCCUPANCY_OVERLAP_DETAIL =
            "Cannot restore occupancy because it overlaps an existing occupancy period";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdRepository households;
    @Autowired private EntityManager entityManager;

    @MockitoSpyBean private HouseholdMembershipRepository memberships;
    @MockitoSpyBean private HouseholdChangeRepository householdChanges;
    @MockitoSpyBean private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private ResidencyLockRepository residencyLocks;

    private ResidencyTestFixtures fixtures;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "cdb").token();
    }

    @AfterEach
    void tearDown() {
        reset(memberships, householdChanges, occupancies);
        fixtures.cleanup();
    }

    @Test
    void cancelLeaveMapsActivePersonConstraintAndRollsBackOnMySql() throws Exception {
        long householdId = createHousehold("L-UQ");
        long membershipId = addScheduledMemberLeave(householdId, LocalDate.of(2100, 1, 1));
        long changeId = householdChanges.findByHousehold_Id(householdId, Pageable.unpaged())
                .getContent().getFirst().getId();

        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '15' for key 'household_membership.uq_membership_active_person'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "household_membership.uq_membership_active_person");
        doThrow(new DataIntegrityViolationException("duplicate", hibernateEx))
                .when(memberships).flush();

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CANCELLATION_CONFLICTS_MEMBERSHIP")))
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_CONFLICTS_MEMBERSHIP")))
                .andExpect(jsonPath("$.detail", is(MEMBERSHIP_OVERLAP_DETAIL)))
                .andReturn();

        assertNoDbLeak(result.getResponse().getContentAsString(),
                "uq_membership_active_person", "household_membership", "Duplicate entry", "SQL");
        HouseholdMembership stored = memberships.findById(membershipId).orElseThrow();
        assertEquals(LocalDate.of(2100, 1, 1), stored.getValidTo());
        assertNotNull(stored.getEndedAt());
        assertNull(householdChanges.findById(changeId).orElseThrow().getCancelledAt());
    }

    @Test
    void cancelLeaveReturnsSafeGenericConflictForUnidentifiedDbErrorAndRollsBack() throws Exception {
        long householdId = createHousehold("L-FK");
        long membershipId = addScheduledMemberLeave(householdId, LocalDate.of(2100, 1, 1));
        long changeId = householdChanges.findByHousehold_Id(householdId, Pageable.unpaged())
                .getContent().getFirst().getId();

        var sql = new SQLIntegrityConstraintViolationException(
                "Cannot add or update a child row: a foreign key constraint fails (`bluemoon_test`.`household_change`, CONSTRAINT `fk_household_change_canceller`)",
                "23000",
                1452);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "fk_household_change_canceller");
        doThrow(new DataIntegrityViolationException("fk error", hibernateEx))
                .when(householdChanges).flush();

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.detail", is(GENERIC_INTEGRITY_DETAIL)))
                .andReturn();

        assertNoDbLeak(result.getResponse().getContentAsString(),
                "household_change", "fk_household_change_canceller", "bluemoon_test",
                "foreign key", "SQL", "DataIntegrityViolation");
        HouseholdMembership stored = memberships.findById(membershipId).orElseThrow();
        assertEquals(LocalDate.of(2100, 1, 1), stored.getValidTo());
        assertNotNull(stored.getEndedAt());
        assertNull(householdChanges.findById(changeId).orElseThrow().getCancelledAt());
    }

    @Test
    void cancelLeaveUsesGenericConflictWhenConstraintNameIsOnlyInDuplicateValue() throws Exception {
        long householdId = createHousehold("L-VAL");
        long membershipId = addScheduledMemberLeave(householdId, LocalDate.of(2100, 1, 1));
        long changeId = householdChanges.findByHousehold_Id(householdId, Pageable.unpaged())
                .getContent().getFirst().getId();

        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_membership_active_person' for key 'household_change.uq_household_change_active_source'",
                "23000",
                1062);
        doThrow(new DataIntegrityViolationException("other unique", sql))
                .when(householdChanges).flush();

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/memberships/{mid}/leave/cancel",
                        householdId, membershipId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.detail", is(GENERIC_INTEGRITY_DETAIL)))
                .andReturn();

        assertNoDbLeak(result.getResponse().getContentAsString(),
                "uq_membership_active_person", "uq_household_change_active_source",
                "household_change", "Duplicate entry", "SQL", "DataIntegrityViolation");
        HouseholdMembership stored = memberships.findById(membershipId).orElseThrow();
        assertEquals(LocalDate.of(2100, 1, 1), stored.getValidTo());
        assertNotNull(stored.getEndedAt());
        assertNull(householdChanges.findById(changeId).orElseThrow().getCancelledAt());
    }

    @Test
    void cancelOccupancyTransferMapsActiveUnitConstraintAndRollsBackTargetDeletion() throws Exception {
        long householdId = createHousehold("O-UQ");
        long unitA = createUnit("A");
        long unitB = createUnit("B");
        long sourceId = moveIn(householdId, unitA, "2020-01-01");
        long targetId = transfer(householdId, unitB, "2100-01-01");
        long transferChangeId = occupancies.findById(targetId).orElseThrow().getOriginChangeId();

        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry '1' for key 'household_occupancy.uq_occupancy_active_unit'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "household_occupancy.uq_occupancy_active_unit");
        AtomicInteger flushCount = new AtomicInteger();
        AtomicBoolean targetDeletedInTxBeforeError = new AtomicBoolean();
        flushTargetDeleteThenThrowOnReopen(
                targetId,
                flushCount,
                targetDeletedInTxBeforeError,
                new DataIntegrityViolationException("duplicate unit", hibernateEx));

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                        householdId, transferChangeId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("OCCUPANCY_OVERLAP")))
                .andExpect(jsonPath("$.detail", is(OCCUPANCY_OVERLAP_DETAIL)))
                .andReturn();

        assertEquals(2, flushCount.get());
        assertTrue(targetDeletedInTxBeforeError.get(),
                "Target deletion must be flushed to MySQL before injecting reopen failure");
        assertNoDbLeak(result.getResponse().getContentAsString(),
                "uq_occupancy_active_unit", "household_occupancy", "Duplicate entry", "SQL");
        assertTrue(occupancies.findById(targetId).isPresent());
        assertEquals(LocalDate.of(2100, 1, 1), occupancies.findById(sourceId).orElseThrow().getValidTo());
        assertNull(occupancyChanges.findById(transferChangeId).orElseThrow().getCancelledAt());
    }

    @Test
    void cancelOccupancyTransferReturnsSafeGenericConflictForUnidentifiedDbErrorAndRollsBack()
            throws Exception {
        long householdId = createHousehold("O-FK");
        long unitA = createUnit("C");
        long unitB = createUnit("D");
        long sourceId = moveIn(householdId, unitA, "2020-01-01");
        long targetId = transfer(householdId, unitB, "2100-01-01");
        long transferChangeId = occupancies.findById(targetId).orElseThrow().getOriginChangeId();

        var sql = new SQLIntegrityConstraintViolationException(
                "Cannot add or update a child row: a foreign key constraint fails (`bluemoon_test`.`household_occupancy`, CONSTRAINT `fk_occupancy_unit`)",
                "23000",
                1452);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "fk_occupancy_unit");
        AtomicInteger flushCount = new AtomicInteger();
        AtomicBoolean targetDeletedInTxBeforeError = new AtomicBoolean();
        flushTargetDeleteThenThrowOnReopen(
                targetId,
                flushCount,
                targetDeletedInTxBeforeError,
                new DataIntegrityViolationException("fk error", hibernateEx));

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                        householdId, transferChangeId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.detail", is(GENERIC_INTEGRITY_DETAIL)))
                .andReturn();

        assertEquals(2, flushCount.get());
        assertTrue(targetDeletedInTxBeforeError.get(),
                "Target deletion must be flushed to MySQL before injecting reopen failure");
        assertNoDbLeak(result.getResponse().getContentAsString(),
                "household_occupancy", "fk_occupancy_unit", "bluemoon_test",
                "foreign key", "SQL", "DataIntegrityViolation");
        assertTrue(occupancies.findById(targetId).isPresent());
        assertEquals(LocalDate.of(2100, 1, 1), occupancies.findById(sourceId).orElseThrow().getValidTo());
        assertNull(occupancyChanges.findById(transferChangeId).orElseThrow().getCancelledAt());
    }

    private void flushTargetDeleteThenThrowOnReopen(
            long targetId,
            AtomicInteger flushCount,
            AtomicBoolean targetDeletedInTxBeforeError,
            DataIntegrityViolationException errorToInject) {
        doAnswer(invocation -> {
            if (flushCount.incrementAndGet() == 1) {
                entityManager.flush();
                targetDeletedInTxBeforeError.set(!occupancies.existsById(targetId));
                return null;
            }
            throw errorToInject;
        }).when(occupancies).flush();
    }

    @Test
    void cancelOccupancyLeaveReturnsSafeGenericConflictForUnknownCauseAndRollsBack() throws Exception {
        long householdId = createHousehold("O-CHK");
        long unitA = createUnit("E");
        long occupancyId = moveIn(householdId, unitA, "2020-01-01");
        mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", householdId, occupancyId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new LeaveOccupancyRequest(LocalDate.of(2100, 2, 1)))))
                .andExpect(status().isOk());
        long leaveChangeId = occupancies.findById(occupancyId).orElseThrow().getEndedByChangeId();

        doThrow(new DataIntegrityViolationException("Check constraint 'ck_occupancy_dates' is violated"))
                .when(occupancies).flush();

        MvcResult result = mvc.perform(post(
                        "/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                        householdId, leaveChangeId)
                        .header("Authorization", bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.detail", is(GENERIC_INTEGRITY_DETAIL)))
                .andReturn();

        assertNoDbLeak(result.getResponse().getContentAsString(),
                "ck_occupancy_dates", "Check constraint", "SQL", "DataIntegrityViolation");
        assertEquals(LocalDate.of(2100, 2, 1), occupancies.findById(occupancyId).orElseThrow().getValidTo());
        assertNull(occupancyChanges.findById(leaveChangeId).orElseThrow().getCancelledAt());
    }

    private void assertNoDbLeak(String responseBody, String... forbiddenFragments) {
        for (String fragment : forbiddenFragments) {
            assertFalse(responseBody.contains(fragment),
                    "Response must not leak internal DB fragment: " + fragment + ", body=" + responseBody);
        }
    }

    private long createHousehold(String codeSuffix) throws Exception {
        long headId = fixtures.createPerson(token, "Head " + codeSuffix + " " + fixtures.suffix());
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                "ERR-" + codeSuffix + "-" + fixtures.suffix().substring(0, 6),
                                headId,
                                LocalDate.of(2020, 1, 1)))))
                .andExpect(status().isCreated())
                .andReturn();
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long addScheduledMemberLeave(long householdId, LocalDate leaveDate) throws Exception {
        long memberId = fixtures.createPerson(token, "Member " + fixtures.suffix());
        MvcResult added = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(
                                memberId, LocalDate.of(2021, 1, 1)))))
                .andExpect(status().isCreated())
                .andReturn();
        long membershipId = mapper.readTree(added.getResponse().getContentAsString())
                .path("membershipId").asLong();
        mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave", householdId, membershipId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(leaveDate))))
                .andExpect(status().isOk());
        return membershipId;
    }

    private long createUnit(String codeSuffix) throws Exception {
        return fixtures.createUnit(token,
                "U-" + codeSuffix + "-" + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT, true);
    }

    private long moveIn(long householdId, long unitId, String validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new MoveInRequest(unitId, LocalDate.parse(validFrom)))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path("occupancyId").asLong();
    }

    private long transfer(long householdId, long unitId, String transferDate) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new TransferOccupancyRequest(unitId, LocalDate.parse(transferDate)))))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path("occupancyId").asLong();
    }

    private String bearer() {
        return "Bearer " + token;
    }
}

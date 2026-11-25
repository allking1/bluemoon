package com.project.bluemoon.residency.controller;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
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
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class HouseholdOccupancyIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository householdChanges;
    @Autowired private HouseholdRepository households;
    @Autowired private ResidencyLockRepository residencyLocks;

    private ResidencyTestFixtures fixtures;
    private String adminToken;
    private String managerToken;
    private String accountantToken;
    private String userToken;
    private long managerId;
    private final AtomicInteger unitSequence = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);

        adminToken = fixtures.createActiveAccount("ADMIN", "occ_admin").token();
        var manager = fixtures.createActiveAccount("MANAGER", "occ_mgr");
        managerId = manager.accountId();
        managerToken = manager.token();
        accountantToken = fixtures.createActiveAccount("ACCOUNTANT", "occ_acc").token();
        userToken = fixtures.createActiveAccount("USER", "occ_usr").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void moveTransferLeaveAndReadHistoryAtBoundaryThenClose() throws Exception {
        long household = createHousehold("OCC-A", LocalDate.of(2020, 1, 1));
        long other = createHousehold("OCC-B", LocalDate.of(2020, 1, 1));
        long firstUnit = createUnit(UnitType.APARTMENT, true);
        long secondUnit = createUnit(UnitType.PENTHOUSE, true);

        moveIn(household, firstUnit, "2019-12-31")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("OCCUPANCY_BEFORE_HEAD")));
        long firstOccupancy = id(moveIn(household, firstUnit, "2020-01-01")
                .andExpect(status().isCreated()), "occupancyId");
        moveIn(other, firstUnit, "2020-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("UNIT_OCCUPANCY_OVERLAP")));
        close(household, "2022-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("HOUSEHOLD_STILL_OCCUPIED")));

        long secondOccupancy = id(transfer(household, secondUnit, "2021-01-01"), "occupancyId");
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("effectiveOn", "2020-12-31").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].occupancyId", is((int) firstOccupancy)))
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(20)))
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.totalPages", is(1)));
        mvc.perform(get("/api/v1/units/{id}/occupancies", firstUnit)
                        .param("effectiveOn", "2021-01-01").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)));
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("effectiveOn", "2021-01-01").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].occupancyId", is((int) secondOccupancy)));
        leave(household, secondOccupancy, "2022-01-01")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo", is("2022-01-01")));
        close(household, "2022-01-01").andExpect(status().isOk());
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));
    }

    @Test
    void cancelsFutureMoveInTransferAndLeaveWithAudit() throws Exception {
        long household = createHousehold("OCC-C", LocalDate.of(2020, 1, 1));
        long firstUnit = createUnit(UnitType.APARTMENT, true);
        long secondUnit = createUnit(UnitType.PENTHOUSE, true);

        long future = id(moveIn(household, firstUnit, "2100-01-01"), "occupancyId");
        long moveInChange = occupancies.findById(future).orElseThrow().getOriginChangeId();
        cancel(household, moveInChange).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelledByAccountId", is((int) managerId)));
        moveIn(household, firstUnit, "2020-01-01").andExpect(status().isCreated());

        long transferTarget = id(transfer(household, secondUnit, "2100-01-01"), "occupancyId");
        long transferChange = occupancies.findById(transferTarget).orElseThrow().getOriginChangeId();
        cancel(household, transferChange).andExpect(status().isOk());
        long sourceId = occupancies.findByHousehold_IdAndValidToIsNull(household).orElseThrow().getId();
        leave(household, sourceId, "2100-02-01").andExpect(status().isOk());
        long leaveChange = occupancies.findById(sourceId).orElseThrow().getEndedByChangeId();
        cancel(household, leaveChange).andExpect(status().isOk());
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(4)))
                .andExpect(jsonPath("$.items[0].cancelledAt").isNotEmpty());
        if (occupancies.findByHousehold_IdIn(java.util.List.of(household)).size() != 1) {
            throw new AssertionError("Only the effective move-in should remain");
        }
    }

    @Test
    void futureTransferMustBeCancelledAfterDependentLeaveIsCancelled() throws Exception {
        long household = createHousehold("OCC-CHAIN", LocalDate.of(2020, 1, 1));
        long firstUnit = createUnit(UnitType.APARTMENT, true);
        long secondUnit = createUnit(UnitType.PENTHOUSE, true);
        moveIn(household, firstUnit, "2020-01-01").andExpect(status().isCreated());
        long targetId = id(transfer(household, secondUnit, "2100-01-01"), "occupancyId");
        long transferChange = occupancies.findById(targetId).orElseThrow().getOriginChangeId();
        leave(household, targetId, "2101-01-01").andExpect(status().isOk());
        cancel(household, transferChange)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CANCELLATION_DEPENDENCY")));
        long leaveChange = occupancies.findById(targetId).orElseThrow().getEndedByChangeId();
        cancel(household, leaveChange).andExpect(status().isOk());
        cancel(household, transferChange).andExpect(status().isOk());
    }

    @Test
    void rejectsCancellationWhenRestoringOccupancyWouldOverlapHouseholdOrUnit() throws Exception {
        long household = createHousehold("OCC-OVERLAP-A", LocalDate.of(2020, 1, 1));
        long otherHousehold = createHousehold("OCC-OVERLAP-B", LocalDate.of(2020, 1, 1));
        long unitA = createUnit(UnitType.APARTMENT, true);
        long unitB = createUnit(UnitType.PENTHOUSE, true);

        long occA = id(moveIn(household, unitA, "2020-01-01").andExpect(status().isCreated()), "occupancyId");
        leave(household, occA, "2100-01-01").andExpect(status().isOk());
        long leaveChange = occupancies.findById(occA).orElseThrow().getEndedByChangeId();

        moveIn(otherHousehold, unitA, "2100-01-01").andExpect(status().isCreated());
        cancel(household, leaveChange)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("OCCUPANCY_OVERLAP")))
                .andExpect(jsonPath("$.detail",
                        is("Cannot restore occupancy because it overlaps an existing occupancy period")));

        long thirdHousehold = createHousehold("OCC-OVERLAP-C", LocalDate.of(2020, 1, 1));
        long occB = id(moveIn(household, unitB, "2100-02-01").andExpect(status().isCreated()), "occupancyId");
        long unitC = createUnit(UnitType.APARTMENT, true);
        long transferTarget = id(transfer(household, unitC, "2100-03-01"), "occupancyId");
        long transferChange = occupancies.findById(transferTarget).orElseThrow().getOriginChangeId();
        moveIn(thirdHousehold, unitB, "2100-03-01").andExpect(status().isCreated());

        cancel(household, transferChange)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("OCCUPANCY_OVERLAP")))
                .andExpect(jsonPath("$.detail",
                        is("Cannot restore occupancy because it overlaps an existing occupancy period")));
        if (occupancies.findById(transferTarget).isEmpty()
                || occupancies.findById(occB).orElseThrow().getValidTo() == null) {
            throw new AssertionError("Failed transfer cancellation must roll back target deletion and source reopen");
        }
    }

    @Test
    void readEndpointsRequireAuthenticatedActiveViewer() throws Exception {
        long household = createHousehold("OCC-READ", LocalDate.of(2020, 1, 1));
        long unit = createUnit(UnitType.APARTMENT, true);
        moveIn(household, unit, "2020-01-01").andExpect(status().isCreated());

        mvc.perform(get("/api/v1/households/{id}/occupancies", household))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/units/{id}/occupancies", unit))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        String pendingToken = fixtures.createPendingAccountToken();
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());

        fixtures.disableAccount(adminToken, managerId);
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsSameUnitTransferAndLeavingEndedOccupancy() throws Exception {
        long household = createHousehold("OCC-STATE", LocalDate.of(2020, 1, 1));
        long unit = createUnit(UnitType.APARTMENT, true);
        long occupancy = id(moveIn(household, unit, "2020-01-01")
                .andExpect(status().isCreated()), "occupancyId");

        mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", household)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferOccupancyRequest(
                                unit, LocalDate.of(2021, 1, 1)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("SAME_UNIT")));

        leave(household, occupancy, "2021-01-01").andExpect(status().isOk());
        leave(household, occupancy, "2022-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("OCCUPANCY_NOT_OPEN")));
    }

    @Test
    void rejectsWrongUnitDatesAndUnauthorizedWrites() throws Exception {
        long household = createHousehold("OCC-D", LocalDate.of(2020, 1, 1));
        long kiosk = createUnit(UnitType.KIOSK, true);
        long draft = createUnit(UnitType.APARTMENT, false);
        long apartment = createUnit(UnitType.APARTMENT, true);
        moveIn(household, kiosk, "2021-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("UNIT_NOT_RESIDENTIAL_ACTIVE")));
        moveIn(household, draft, "2021-01-01")
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(apartment, LocalDate.of(2021, 1, 1)))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(apartment, LocalDate.of(2021, 1, 1)))))
                .andExpect(status().isForbidden());
        moveIn(household, apartment, "2021-01-01").andExpect(status().isCreated());
        moveIn(household, apartment, "2022-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("HOUSEHOLD_OCCUPANCY_OVERLAP")));

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));
        mvc.perform(get("/api/v1/units/{id}/occupancies", apartment)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));

        mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(apartment, LocalDate.of(2022, 1, 1)))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsMalformedJsonAndUnparseableDateInWritePayloads() throws Exception {
        long household = createHousehold("OCC-BAD-REQ", LocalDate.of(2020, 1, 1));
        long unit = createUnit(UnitType.APARTMENT, true);

        mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitId\": " + unit + ", \"validFrom\":}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));

        mvc.perform(post("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitId\": " + unit + ", \"validFrom\": \"not-a-date\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));

        mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", household)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitId\": " + unit + ", \"transferDate\": \"invalid-date\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));

        mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", household, 1L)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validTo\": \"invalid-date\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));
    }

    @Test
    void rejectsMismatchedParameterTypesInOccupancyRequests() throws Exception {
        long household = createHousehold("OCC-TYPE-ERR", LocalDate.of(2020, 1, 1));
        long unit = createUnit(UnitType.APARTMENT, true);

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("effectiveOn", "not-a-date")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("page", "abc")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));

        mvc.perform(get("/api/v1/households/{id}/occupancies", "not-a-number")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));

        mvc.perform(get("/api/v1/units/{id}/occupancies", "not-a-number")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));
    }

    @Test
    void rejectsInvalidPageBoundsInOccupancyReadQueries() throws Exception {
        long household = createHousehold("OCC-PAGE-ERR", LocalDate.of(2020, 1, 1));
        long unit = createUnit(UnitType.APARTMENT, true);

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("page", "-1")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("size", "0")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .param("size", "101")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .param("page", "-1")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .param("size", "0")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .param("size", "101")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .param("page", "-1")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .param("size", "0")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));

        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .param("size", "101")
                        .header("Authorization", bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));
    }

    private long createHousehold(String code, LocalDate from) throws Exception {
        long personId = fixtures.createPerson(managerToken, code + " head");
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(code, personId, from))))
                .andExpect(status().isCreated()).andReturn();
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long createUnit(UnitType type, boolean active) throws Exception {
        String code = type.name() + "-" + fixtures.suffix().substring(0, 6) + "-"
                + unitSequence.incrementAndGet();
        return fixtures.createUnit(managerToken, code, type, active);
    }

    private ResultActions moveIn(long householdId, long unitId, String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new MoveInRequest(unitId, LocalDate.parse(on)))));
    }

    private ResultActions transfer(long householdId, long unitId, String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new TransferOccupancyRequest(unitId, LocalDate.parse(on)))))
                .andExpect(status().isOk());
    }

    private ResultActions leave(long householdId, long occupancyId, String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", householdId, occupancyId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new LeaveOccupancyRequest(LocalDate.parse(on)))));
    }

    private ResultActions close(long householdId, String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/close", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new CloseHouseholdRequest(LocalDate.parse(on)))));
    }

    private ResultActions cancel(long householdId, long changeId) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                householdId, changeId).header("Authorization", bearer()));
    }

    private long id(ResultActions action, String field) throws Exception {
        MvcResult result = action.andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path(field).asLong();
    }

    private String bearer() { return "Bearer " + managerToken; }
}

package com.project.bluemoon.residency.controller;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.UnitRepository;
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
import jakarta.servlet.Filter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

@SpringBootTest
class HouseholdOccupancyIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper mapper;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository householdChanges;
    @Autowired private HouseholdRepository households;
    @Autowired private UnitRepository units;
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
    private long managerId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilter(springSecurityFilterChain).build();
        clean();
        AppRole managerRole = findOrCreateRole(RoleCode.MANAGER, "Manager");
        AppRole accountantRole = findOrCreateRole(RoleCode.ACCOUNTANT, "Accountant");
        AppRole userRole = findOrCreateRole(RoleCode.USER, "User");
        UserAccount manager = new UserAccount("occupancy_manager", passwordEncoder.encode("password"),
                AccountStatus.ACTIVE);
        manager.setPerson(persons.save(new Person("Manager")));
        manager.addRole(managerRole, null);
        managerId = accounts.save(manager).getId();
        UserAccount accountant = new UserAccount("occupancy_accountant", passwordEncoder.encode("password"),
                AccountStatus.ACTIVE);
        accountant.setPerson(persons.save(new Person("Accountant")));
        accountant.addRole(accountantRole, null);
        accounts.save(accountant);
        UserAccount user = new UserAccount("occupancy_user", passwordEncoder.encode("password"),
                AccountStatus.ACTIVE);
        user.setPerson(persons.save(new Person("User")));
        user.addRole(userRole, null);
        accounts.save(user);
        managerToken = login("occupancy_manager");
        accountantToken = login("occupancy_accountant");
        userToken = login("occupancy_user");
    }

    @AfterEach
    void tearDown() {
        clean();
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
        if (occupancies.count() != 1) {
            throw new AssertionError("Only the effective move-in should remain");
        }
    }

    @Test
    void futureTransferMustBeCancelledAfterDependentLeave() throws Exception {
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

        UserAccount manager = accounts.findById(managerId).orElseThrow();
        manager.setStatus(AccountStatus.PENDING_VERIFICATION);
        accounts.saveAndFlush(manager);
        mvc.perform(get("/api/v1/households/{id}/occupancies", household)
                        .header("Authorization", bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/units/{id}/occupancies", unit)
                        .header("Authorization", bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/households/{id}/occupancy-changes", household)
                        .header("Authorization", bearer()))
                .andExpect(status().isForbidden());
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
        Long personId = persons.save(new Person(code + " head")).getId();
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(code, personId, from))))
                .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private long createUnit(UnitType type, boolean active) {
        String code = type.name() + "-" + (units.count() + 1);
        UnitEntity unit = new UnitEntity(code, (short) 1, type, new BigDecimal("70.00"),
                managerId, Instant.now());
        if (active) unit.activate(Instant.now());
        return units.saveAndFlush(unit).getId();
    }

    private org.springframework.test.web.servlet.ResultActions moveIn(long householdId, long unitId,
                                                                         String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new MoveInRequest(unitId, LocalDate.parse(on)))));
    }

    private org.springframework.test.web.servlet.ResultActions transfer(long householdId, long unitId,
                                                                          String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new TransferOccupancyRequest(unitId, LocalDate.parse(on)))))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions leave(long householdId, long occupancyId,
                                                                       String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", householdId, occupancyId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new LeaveOccupancyRequest(LocalDate.parse(on)))));
    }

    private org.springframework.test.web.servlet.ResultActions close(long householdId,
                                                                       String on) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/close", householdId)
                .header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new CloseHouseholdRequest(LocalDate.parse(on)))));
    }

    private org.springframework.test.web.servlet.ResultActions cancel(long householdId,
                                                                        long changeId) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                householdId, changeId).header("Authorization", bearer()));
    }

    private long id(org.springframework.test.web.servlet.ResultActions action, String field) throws Exception {
        MvcResult result = action.andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path(field).asLong();
    }

    private String bearer() { return "Bearer " + managerToken; }

    private String login(String username) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LoginRequest(username, "password"))))
                .andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path("accessToken").asText();
    }

    private void clean() {
        occupancies.deleteAll();
        occupancyChanges.deleteAll();
        memberships.deleteAll();
        householdChanges.deleteAll();
        households.deleteAll();
        units.deleteAll();
        auditLogs.deleteAll();
        refreshTokens.deleteAll();
        verificationRequests.deleteAll();
        accounts.deleteAll();
        persons.deleteAll();
    }

    private AppRole findOrCreateRole(RoleCode code, String name) {
        return roles.findByRoleCode(code)
                .orElseGet(() -> roles.save(new AppRole(code, name)));
    }
}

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
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import jakarta.servlet.Filter;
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

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class HouseholdControllerIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private HouseholdMembershipRepository memberships;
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
    private String userToken;
    private Long headPersonId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilter(springSecurityFilterChain).build();
        memberships.deleteAll();
        households.deleteAll();
        auditLogs.deleteAll();
        refreshTokens.deleteAll();
        verificationRequests.deleteAll();
        accounts.deleteAll();
        persons.deleteAll();
        roles.deleteAll();

        AppRole managerRole = roles.save(new AppRole(RoleCode.MANAGER, "Ban quản lý"));
        AppRole userRole = roles.save(new AppRole(RoleCode.USER, "Cư dân"));
        Person managerPerson = persons.save(new Person("Manager"));
        Person userPerson = persons.save(new Person("User"));
        headPersonId = persons.save(new Person("Head")).getId();

        UserAccount manager = new UserAccount("residency_manager", passwordEncoder.encode("password"), AccountStatus.ACTIVE);
        manager.setPerson(managerPerson);
        manager.addRole(managerRole, null);
        accounts.save(manager);

        UserAccount user = new UserAccount("residency_user", passwordEncoder.encode("password"), AccountStatus.ACTIVE);
        user.setPerson(userPerson);
        user.addRole(userRole, null);
        accounts.save(user);

        managerToken = login("residency_manager");
        userToken = login("residency_user");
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
                                + ",\"validFrom\":\"wrong-date\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(0, households.count());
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
}

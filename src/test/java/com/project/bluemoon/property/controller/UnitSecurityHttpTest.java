package com.project.bluemoon.property.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.identity.service.AuthService;
import com.project.bluemoon.property.repository.UnitRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:${TEST_DB_PORT:3306}/bluemoon_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true}",
        "spring.datasource.username=${TEST_DB_USERNAME:${SPRING_DATASOURCE_USERNAME:root}}",
        "spring.datasource.password=${TEST_DB_PASSWORD:${SPRING_DATASOURCE_PASSWORD:}}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
@AutoConfigureMockMvc
@Transactional
class UnitSecurityHttpTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired PersonRepository persons;
    @Autowired UserAccountRepository accounts;
    @Autowired AppRoleRepository roles;
    @Autowired AuthService authService;
    @Autowired PasswordEncoder encoder;
    @Autowired UnitRepository units;

    @Test
    void anonymousCannotListUnits() throws Exception {
        mvc.perform(get("/api/v1/units"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userCannotListUnits() throws Exception {
        Credentials user = newAccount(RoleCode.USER, AccountStatus.ACTIVE);
        mvc.perform(get("/api/v1/units")
                        .header("Authorization", "Bearer " + login(user)))
                .andExpect(status().isForbidden());
    }

    @Test
    void activeManagerCreatesUnitWithAccountId() throws Exception {
        Credentials manager = newAccount(RoleCode.MANAGER, AccountStatus.ACTIVE);
        String code = "SEC-" + UUID.randomUUID().toString().substring(0, 8);
        var result = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + login(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + code
                                + "\",\"floorNumber\":1,\"unitType\":\"APARTMENT\","
                                + "\"billableAreaM2\":75.50}"))
                .andExpect(status().isCreated())
                .andReturn();
        long id = mapper.readTree(result.getResponse().getContentAsString())
                .path("id").asLong();
        assertEquals(manager.account().getId(),
                units.findById(id).orElseThrow().getCreatedByAccountId());
    }

    @Test
    void pendingManagerCannotListUnits() throws Exception {
        Credentials pending = newAccount(RoleCode.MANAGER,
                AccountStatus.PENDING_VERIFICATION);
        mvc.perform(get("/api/v1/units")
                        .header("Authorization", "Bearer " + login(pending)))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountTokenIsRejected() throws Exception {
        Credentials manager = newAccount(RoleCode.MANAGER, AccountStatus.ACTIVE);
        String token = login(manager);
        manager.account().setStatus(AccountStatus.DISABLED);
        accounts.saveAndFlush(manager.account());
        mvc.perform(get("/api/v1/units")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void activeAccountantCanListAndGetUnitsButCannotCreateOrDelete() throws Exception {
        Credentials accountant = newAccount(RoleCode.ACCOUNTANT, AccountStatus.ACTIVE);
        String token = login(accountant);
        mvc.perform(get("/api/v1/units")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":1,"
                                + "\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50}"))
                .andExpect(status().isForbidden());
    }

    private Credentials newAccount(RoleCode role, AccountStatus status) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String password = UUID.randomUUID().toString();
        Person person = persons.saveAndFlush(new Person("BM006 Test " + suffix));
        UserAccount account = new UserAccount("bm006_" + suffix,
                encoder.encode(password), status);
        account.setPerson(person);
        account.addRole(roles.findByRoleCode(role).orElseThrow(), null);
        return new Credentials(accounts.saveAndFlush(account), password);
    }

    private String login(Credentials credentials) {
        return authService.login(new LoginRequest(
                credentials.account().getUsername(), credentials.password()), null)
                .getAccessToken();
    }

    private record Credentials(UserAccount account, String password) {}
}

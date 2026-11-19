package com.project.bluemoon.property.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:${TEST_DB_PORT:3306}/bluemoon_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true}",
        "spring.datasource.username=${TEST_DB_USERNAME:${SPRING_DATASOURCE_USERNAME:root}}",
        "spring.datasource.password=${TEST_DB_PASSWORD:${SPRING_DATASOURCE_PASSWORD:}}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
@AutoConfigureMockMvc
class UnitOwnershipSecurityAndConcurrencyHttpTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired PersonRepository persons;
    @Autowired UserAccountRepository accounts;
    @Autowired AppRoleRepository roles;
    @Autowired AuditLogRepository auditLogs;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired AuthService authService;
    @Autowired PasswordEncoder encoder;
    @Autowired UnitRepository units;
    @Autowired UnitOwnershipRepository ownerships;
    @Autowired BillingResponsibilityRepository responsibilities;
    @Autowired TransactionTemplate tx;

    private final List<Long> unitIds = new ArrayList<>();
    private final List<Long> accountIds = new ArrayList<>();
    private final List<Long> personIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        try {
            tx.executeWithoutResult(status -> {
                for (Long unitId : unitIds) {
                    responsibilities.deleteAll(responsibilities.findAllByUnitIdOrderByTimeline(unitId));
                    ownerships.deleteAll(ownerships.findAllByUnitIdOrderByTimeline(unitId));
                }
                responsibilities.flush();
                ownerships.flush();
                for (Long unitId : unitIds) {
                    units.findById(unitId).ifPresent(units::delete);
                }
                units.flush();

                for (Long accountId : accountIds) {
                    auditLogs.deleteAll(auditLogs.findByActorAccountIdOrderByOccurredAtDesc(
                            accountId, Pageable.unpaged()));
                    refreshTokens.deleteAll(refreshTokens.findAll().stream()
                            .filter(t -> t.getAccount().getId().equals(accountId))
                            .toList());
                }
                auditLogs.flush();
                refreshTokens.flush();
                for (Long accountId : accountIds) {
                    accounts.findById(accountId).ifPresent(accounts::delete);
                }
                accounts.flush();
                for (Long personId : personIds) {
                    persons.findById(personId).ifPresent(persons::delete);
                }
                persons.flush();
            });
        } finally {
            unitIds.clear();
            accountIds.clear();
            personIds.clear();
        }
    }

    @Test
    void ownershipAndBillingEndpointsEnforceRoleMatrixAndReturn201Location() throws Exception {
        String mgrToken = loginNewAccount(RoleCode.MANAGER, AccountStatus.ACTIVE);
        String accToken = loginNewAccount(RoleCode.ACCOUNTANT, AccountStatus.ACTIVE);
        String userToken = loginNewAccount(RoleCode.USER, AccountStatus.ACTIVE);
        String pendingToken = loginNewAccount(RoleCode.MANAGER, AccountStatus.PENDING_VERIFICATION);

        UnitEntity unit = newActiveUnit();
        Person owner = newPerson();
        Person newOwner = newPerson();

        // Anonymous -> 401; USER / MANAGER PENDING -> 403
        mvc.perform(get("/api/v1/units/{id}/ownerships", unit.getId()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/units/{id}/billing-responsibilities", unit.getId())
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());

        // ACCOUNTANT đọc được list, nhưng bị 403 với tất cả thao tác ghi BM-007
        mvc.perform(get("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + accToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/units/{id}/billing-responsibilities", unit.getId())
                        .header("Authorization", "Bearer " + accToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerPersonId\":" + owner.getId() + ",\"validFrom\":\"2026-01-01\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unit.getId())
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responsiblePersonId\":" + owner.getId()
                                + ",\"responsibilityType\":\"BUILDING_TENANT\""
                                + ",\"validFrom\":\"2026-01-01\",\"evidenceRef\":\"HD-1\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/units/{id}/ownerships/transfer", unit.getId())
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transferDate\":\"2026-02-01\",\"newOwners\":[{\"ownerPersonId\":"
                                + newOwner.getId() + "}]}"))
                .andExpect(status().isForbidden());

        // MANAGER POST ownership -> 201 + Location; ACCOUNTANT GET by Location -> 200
        var ownershipRes = mvc.perform(post("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerPersonId\":" + owner.getId()
                                + ",\"sharePercentage\":100.00,\"validFrom\":\"2026-01-01\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn();
        String ownershipLocation = ownershipRes.getResponse().getHeader("Location");
        long ownershipId = mapper.readTree(ownershipRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get(ownershipLocation).header("Authorization", "Bearer " + accToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownershipId));

        // MANAGER POST billing-responsibility -> 201 + Location; ACCOUNTANT GET by Location -> 200
        var respRes = mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unit.getId())
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responsiblePersonId\":" + owner.getId()
                                + ",\"responsibilityType\":\"OWNER\""
                                + ",\"ownershipId\":" + ownershipId
                                + ",\"validFrom\":\"2026-01-01\",\"evidenceRef\":\"BB-OWNER\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn();
        String respLocation = respRes.getResponse().getHeader("Location");
        long respId = mapper.readTree(respRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get(respLocation).header("Authorization", "Bearer " + accToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(respId));

        // ACCOUNTANT bị 403 trên 2 endpoint /close; MANAGER /close thành công -> 200 + audit V8
        mvc.perform(post("/api/v1/units/{id}/billing-responsibilities/{respId}/close", unit.getId(), respId)
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validTo\":\"2026-03-01\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/units/{id}/ownerships/{ownershipId}/close", unit.getId(), ownershipId)
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validTo\":\"2026-03-01\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/units/{id}/billing-responsibilities/{respId}/close", unit.getId(), respId)
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validTo\":\"2026-03-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo").value("2026-03-01"))
                .andExpect(jsonPath("$.closedByAccountId").isNumber())
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        mvc.perform(post("/api/v1/units/{id}/ownerships/{ownershipId}/close", unit.getId(), ownershipId)
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validTo\":\"2026-03-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo").value("2026-03-01"))
                .andExpect(jsonPath("$.closedByAccountId").isNumber())
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        // Mở lại sở hữu từ 2026-03-01 (sau khi đã đóng kỳ cũ), rồi chuyển nhượng bởi MANAGER -> 200
        var reopenedRes = mvc.perform(post("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerPersonId\":" + owner.getId()
                                + ",\"sharePercentage\":100.00,\"validFrom\":\"2026-03-01\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long reopenedId = mapper.readTree(reopenedRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(post("/api/v1/units/{id}/ownerships/transfer", unit.getId())
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transferDate\":\"2026-04-01\""
                                + ",\"newOwners\":[{\"ownerPersonId\":" + newOwner.getId()
                                + ",\"sharePercentage\":100.00}]"
                                + ",\"billingResponsiblePersonId\":" + newOwner.getId()
                                + ",\"billingEvidenceRef\":\"HD-CN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ownerPersonId").value(newOwner.getId()));
        assertEquals("2026-04-01",
                ownerships.findById(reopenedId).orElseThrow().getValidTo().toString());

        // Body validation sai -> 400
        mvc.perform(post("/api/v1/units/{id}/ownerships", unit.getId())
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerPersonId\":" + owner.getId() + "}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentAssignBillingResponsibilityAllowsOnlyOneWinner() throws Exception {
        String mgrToken = loginNewAccount(RoleCode.MANAGER, AccountStatus.ACTIVE);
        UnitEntity unit = newActiveUnit();
        Person tenantA = newPerson();
        Person tenantB = newPerson();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = pool.submit(() -> assignTenantAfterLatch(
                    ready, start, mgrToken, unit.getId(), tenantA.getId(), "HD-1"));
            Future<Integer> second = pool.submit(() -> assignTenantAfterLatch(
                    ready, start, mgrToken, unit.getId(), tenantB.getId(), "HD-2"));
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();

            List<Integer> statuses = List.of(
                    first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS))
                    .stream().sorted().toList();
            assertEquals(List.of(201, 409), statuses);
        }
        assertEquals(1, responsibilities.findAllByUnitIdOrderByTimeline(unit.getId()).size());
    }

    private int assignTenantAfterLatch(
            CountDownLatch ready, CountDownLatch start,
            String token, long unitId, long personId, String evidence) throws Exception {
        ready.countDown();
        start.await(10, TimeUnit.SECONDS);
        return mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unitId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responsiblePersonId\":" + personId
                                + ",\"responsibilityType\":\"BUILDING_TENANT\""
                                + ",\"validFrom\":\"2026-01-01\""
                                + ",\"evidenceRef\":\"" + evidence + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private Person newPerson() {
        Person p = persons.saveAndFlush(new Person("BM007 Person " + UUID.randomUUID().toString().substring(0, 8)));
        personIds.add(p.getId());
        return p;
    }

    private UnitEntity newActiveUnit() {
        String code = "B7H-" + UUID.randomUUID().toString().substring(0, 8);
        Long creatorId = accountIds.getFirst();
        UnitEntity u = new UnitEntity(code, (short) 2, UnitType.APARTMENT, new BigDecimal("70.00"),
                creatorId, Instant.parse("2026-01-01T00:00:00Z"));
        u.activate(Instant.parse("2026-01-01T00:00:00Z"));
        UnitEntity saved = units.saveAndFlush(u);
        unitIds.add(saved.getId());
        return saved;
    }

    private String loginNewAccount(RoleCode role, AccountStatus status) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String pw = UUID.randomUUID().toString();
        Person p = persons.saveAndFlush(new Person("Actor " + suffix));
        personIds.add(p.getId());

        UserAccount acc = new UserAccount("bm007_" + suffix, encoder.encode(pw), status);
        acc.setPerson(p);
        acc.addRole(roles.findByRoleCode(role).orElseThrow(), null);
        UserAccount saved = accounts.saveAndFlush(acc);
        accountIds.add(saved.getId());
        return authService.login(new LoginRequest(saved.getUsername(), pw), null).getAccessToken();
    }
}

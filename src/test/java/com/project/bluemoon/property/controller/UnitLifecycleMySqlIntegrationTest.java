package com.project.bluemoon.property.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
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
import com.project.bluemoon.property.repository.UnitRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:${TEST_DB_PORT:3306}/bluemoon_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true}",
        "spring.datasource.username=${TEST_DB_USERNAME:${SPRING_DATASOURCE_USERNAME:root}}",
        "spring.datasource.password=${TEST_DB_PASSWORD:${SPRING_DATASOURCE_PASSWORD:}}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
@AutoConfigureMockMvc
class UnitLifecycleMySqlIntegrationTest {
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

    private final List<Long> unitIds = new ArrayList<>();
    private final List<Long> accountIds = new ArrayList<>();
    private final List<Long> personIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        unitIds.forEach(id -> {
            if (units.existsById(id)) {
                units.deleteById(id);
            }
        });
        units.flush();

        for (Long accountId : accountIds) {
            auditLogs.deleteAllByIdInBatch(auditLogs
                    .findByActorAccountIdOrderByOccurredAtDesc(accountId, Pageable.unpaged())
                    .stream().map(log -> log.getId()).toList());
            refreshTokens.deleteAllByIdInBatch(refreshTokens.findAll().stream()
                    .filter(t -> accountId.equals(t.getAccount().getId()))
                    .map(t -> t.getId())
                    .toList());
        }
        accountIds.forEach(accounts::deleteById);
        accounts.flush();
        personIds.forEach(persons::deleteById);
        persons.flush();
    }

    @Test
    void fullLifecycleEnforcesVersionImmutableFieldsAndDeleteGuardsOnMySql() throws Exception {
        String token = loginManager();
        String code = "LC-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        // 1. Tạo DRAFT (chưa có diện tích) -> 201, version = 0
        var createdRes = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + code + "\",\"floorNumber\":1,\"unitType\":\"APARTMENT\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        long unitId = mapper.readTree(createdRes.getResponse().getContentAsString()).path("id").asLong();
        unitIds.add(unitId);

        // 2. Kích hoạt thiếu diện tích -> 409 UNIT_CANNOT_ACTIVATE
        mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("UNIT_CANNOT_ACTIVATE"));

        // 3. Cập nhật DRAFT bổ sung diện tích -> 200, version tăng lên 1
        mvc.perform(put("/api/v1/units/{id}", unitId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + code
                                + "\",\"floorNumber\":2,\"unitType\":\"APARTMENT\","
                                + "\"billableAreaM2\":75.50,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        // 4. Gửi PUT với version cũ (0) -> 409 UNIT_VERSION_CONFLICT
        mvc.perform(put("/api/v1/units/{id}", unitId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + code
                                + "\",\"floorNumber\":2,\"unitType\":\"APARTMENT\","
                                + "\"billableAreaM2\":75.50,\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("UNIT_VERSION_CONFLICT"));

        // 5. Kích hoạt -> 200, ACTIVE
        var activated = mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        JsonNode activeNode = mapper.readTree(activated.getResponse().getContentAsString());
        long activeVersion = activeNode.path("version").asLong();

        // 6. Đổi floorNumber/unitCode khi ACTIVE (giữ area + type) -> 200
        String renamed = code + "B";
        var activeUpdated = mvc.perform(put("/api/v1/units/{id}", unitId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + renamed
                                + "\",\"floorNumber\":3,\"unitType\":\"APARTMENT\","
                                + "\"billableAreaM2\":75.50,\"version\":" + activeVersion + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unitCode").value(renamed))
                .andReturn();
        long nextVersion = mapper.readTree(activeUpdated.getResponse().getContentAsString()).path("version").asLong();

        // 7. Đổi diện tích sau ACTIVE -> 409 ACTIVE_UNIT_FIELDS_IMMUTABLE
        mvc.perform(put("/api/v1/units/{id}", unitId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + renamed
                                + "\",\"floorNumber\":3,\"unitType\":\"APARTMENT\","
                                + "\"billableAreaM2\":80.00,\"version\":" + nextVersion + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ACTIVE_UNIT_FIELDS_IMMUTABLE"));

        // 8. Xóa căn đã ACTIVE -> 409 ONLY_DRAFT_UNIT_CAN_BE_DELETED
        mvc.perform(delete("/api/v1/units/{id}", unitId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ONLY_DRAFT_UNIT_CAN_BE_DELETED"));

        // 9. Tạo DRAFT thứ hai rồi xóa cứng -> 204 -> GET lại 404
        String draft2Code = code + "-D2";
        var draft2Res = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"" + draft2Code + "\",\"floorNumber\":1,\"unitType\":\"KIOSK\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long draft2Id = mapper.readTree(draft2Res.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(delete("/api/v1/units/{id}", draft2Id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/units/{id}", draft2Id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    private String loginManager() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String pw = UUID.randomUUID().toString();
        Person p = persons.saveAndFlush(new Person("LC Mgr " + suffix));
        personIds.add(p.getId());

        UserAccount acc = new UserAccount("lc_" + suffix, encoder.encode(pw), AccountStatus.ACTIVE);
        acc.setPerson(p);
        acc.addRole(roles.findByRoleCode(RoleCode.MANAGER).orElseThrow(), null);
        UserAccount saved = accounts.saveAndFlush(acc);
        accountIds.add(saved.getId());

        return authService.login(new LoginRequest(saved.getUsername(), pw), null).getAccessToken();
    }
}

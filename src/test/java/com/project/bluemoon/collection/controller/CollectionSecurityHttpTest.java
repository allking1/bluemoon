package com.project.bluemoon.collection.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CollectionSecurityHttpTest {
    private static final String SQL_INSERT_PERSON = loadSql("collection/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("collection/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("collection/insert_user_role.sql");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void anonymousAndPendingUsersAreBlocked() throws Exception {
        mvc.perform(get("/api/v1/payments")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "anon-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        String pendingToken = registerAndLoginPendingUser();
        mvc.perform(get("/api/v1/payments").header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + pendingToken)
                        .header("Idempotency-Key", "pend-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "payerName": "Pending",
                                  "totalAmount": 100000,
                                  "paymentMethod": "CASH",
                                  "receipts": [
                                    { "purposeType": "FEE", "invoiceLineId": 1, "amount": 100000 }
                                  ]
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void enforcesRoleMatrixAcrossAccountantManagerAdminAndUser() throws Exception {
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT");
        String managerToken = createActiveUserAndLogin("MANAGER");
        String adminToken = createActiveUserAndLogin("ADMIN");
        String userToken = createActiveUserAndLogin("USER");

        String validBody = """
                {
                  "payerName": "Sec Test",
                  "totalAmount": 100000,
                  "paymentMethod": "CASH",
                  "receipts": [
                    { "purposeType": "FEE", "invoiceLineId": 1, "amount": 100000 }
                  ]
                }
                """;

        // ACCOUNTANT & MANAGER đọc được GET /payments; ADMIN & USER bị 403
        mvc.perform(get("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/payments")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/payments")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/payments")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // Chỉ ACCOUNTANT được ghi thu và VOID; MANAGER, ADMIN, USER đều bị 403
        for (String forbiddenToken : new String[] {managerToken, adminToken, userToken}) {
            mvc.perform(post("/api/v1/payments")
                            .header("Authorization", "Bearer " + forbiddenToken)
                            .header("Idempotency-Key", "sec-post")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validBody))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/payments/1/void")
                            .header("Authorization", "Bearer " + forbiddenToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"Unauthorized void\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    private String createActiveUserAndLogin(String roleCode) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "col_sec_" + roleCode.toLowerCase() + "_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);

        long personId = insertAndGetId(SQL_INSERT_PERSON, "Collection Sec " + shortId);
        long accountId = insertAndGetId(
                SQL_INSERT_ACTIVE_ACCOUNT, personId, username, passwordEncoder.encode(password));
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);
        return login(username, password);
    }

    private String registerAndLoginPendingUser() throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "col_pend_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
        MvcResult reg = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "claimedFullName", "Pending " + shortId))))
                .andReturn();
        assertEquals(201, reg.getResponse().getStatus());
        return login(username, password);
    }

    private String login(String username, String password) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andReturn();
        assertEquals(200, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("accessToken").asText();
    }

    private long insertAndGetId(String sql, Object... params) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(conn -> {
            PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            return ps;
        }, keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    private static String loadSql(String path) {
        try {
            return StreamUtils.copyToString(new ClassPathResource(path).getInputStream(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}

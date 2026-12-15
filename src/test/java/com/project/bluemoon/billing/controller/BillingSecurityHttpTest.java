package com.project.bluemoon.billing.controller;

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
class BillingSecurityHttpTest {
    private static final String SQL_INSERT_PERSON = loadSql("billing/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("billing/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("billing/insert_user_role.sql");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void anonymousAndPendingUsersAreBlocked() throws Exception {
        mvc.perform(get("/api/v1/fee-types")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/invoices")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/invoices/export/excel")).andExpect(status().isUnauthorized());

        String pendingToken = registerAndLoginPendingUser();
        mvc.perform(get("/api/v1/fee-types").header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invoices").header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invoices/export/excel").header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void enforcesRoleMatrixAcrossManagerAccountantAdminAndUser() throws Exception {
        String managerToken = createActiveUserAndLogin("MANAGER");
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT");
        String adminToken = createActiveUserAndLogin("ADMIN");
        String userToken = createActiveUserAndLogin("USER");

        String code = "SEC_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String createFeeBody = mapper.writeValueAsString(Map.of(
                "feeCode", code,
                "feeName", "Phí bảo mật test",
                "calculationMethod", "FIXED",
                "unitOfMeasure", "căn",
                "mandatory", true,
                "active", true));

        // BM-010: MANAGER tạo & xem được; ACCOUNTANT chỉ xem được; ADMIN & USER bị 403
        mvc.perform(post("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createFeeBody))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createFeeBody))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // BM-011 / BM-012: MANAGER & ACCOUNTANT xem được /invoices; MANAGER bị 403 khi lập hóa đơn; ADMIN bị 403
        mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/invoices/generate-monthly")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingMonth\":\"2026-12\",\"dueDate\":\"2026-12-20\",\"issueImmediately\":false}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        // BM-012 / L-07: USER ACTIVE được phép gọi GET /api/v1/invoices (service tự ép lọc theo personId của mình)
        mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // Export bảng tổng hợp Excel: chỉ MANAGER & ACCOUNTANT được xuất; ADMIN & USER bị 403
        mvc.perform(get("/api/v1/invoices/export/excel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/invoices/export/excel")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/invoices/export/excel")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invoices/export/excel")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    private String createActiveUserAndLogin(String roleCode) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "bill_sec_" + roleCode.toLowerCase() + "_" + shortId;
        String password = UUID.randomUUID().toString();

        long personId = insertAndGetId(SQL_INSERT_PERSON, "Billing Sec " + shortId);
        long accountId = insertAndGetId(
                SQL_INSERT_ACTIVE_ACCOUNT, personId, username, passwordEncoder.encode(password));
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);
        return login(username, password);
    }

    private String registerAndLoginPendingUser() throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "bill_pend_" + shortId;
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

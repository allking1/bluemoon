package com.project.bluemoon.collection.service;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.util.StreamUtils;

/**
 * Kiểm thử tích hợp end-to-end KHÔNG gắn {@code @Transactional} để transaction nghiệp vụ commit thật,
 * xác minh các listener {@code AFTER_COMMIT} của billing và collection gửi thông báo vào hộp thư cư dân.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BillingCollectionNotificationMySqlIntegrationTest {
    private static final String SQL_INSERT_PERSON = loadSql("collection/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("collection/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("collection/insert_user_role.sql");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void issuingInvoiceAndRecordingPaymentDeliverRealNotificationsToResidentInbox() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        List<Long> accountIds = new ArrayList<>();
        List<Long> personIds = new ArrayList<>();
        Long unitId = null;
        Long feeTypeId = null;
        Long invoiceId = null;
        Long paymentId = null;

        try {
            TestActor manager = createActiveUserAndLogin("MANAGER", suffix, accountIds, personIds);
            TestActor accountant = createActiveUserAndLogin("ACCOUNTANT", suffix, accountIds, personIds);
            TestActor resident = createActiveUserAndLogin("USER", suffix, accountIds, personIds);

            // 1. Thiết lập căn hộ ACTIVE, sở hữu và trách nhiệm chịu phí cho cư dân
            MvcResult unitRes = mvc.perform(post("/api/v1/units")
                            .header("Authorization", "Bearer " + manager.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "unitCode", "NTF-" + suffix,
                                    "floorNumber", 2,
                                    "unitType", "APARTMENT",
                                    "billableAreaM2", new BigDecimal("65.00")))))
                    .andExpect(status().isCreated())
                    .andReturn();
            unitId = mapper.readTree(unitRes.getResponse().getContentAsString()).path("id").asLong();

            mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                            .header("Authorization", "Bearer " + manager.token()))
                    .andExpect(status().isOk());

            MvcResult ownRes = mvc.perform(post("/api/v1/units/{id}/ownerships", unitId)
                            .header("Authorization", "Bearer " + manager.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "ownerPersonId", resident.personId(),
                                    "sharePercentage", new BigDecimal("100.00"),
                                    "validFrom", "2026-01-01"))))
                    .andExpect(status().isCreated())
                    .andReturn();
            long ownershipId = mapper.readTree(ownRes.getResponse().getContentAsString()).path("id").asLong();

            mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unitId)
                            .header("Authorization", "Bearer " + manager.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "responsiblePersonId", resident.personId(),
                                    "responsibilityType", "OWNER",
                                    "ownershipId", ownershipId,
                                    "validFrom", "2026-01-01",
                                    "evidenceRef", "HD-NTF-" + suffix))))
                    .andExpect(status().isCreated());

            MvcResult ftRes = mvc.perform(post("/api/v1/fee-types")
                            .header("Authorization", "Bearer " + manager.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "feeCode", "NTF_" + suffix,
                                    "feeName", "Phi thong bao " + suffix,
                                    "calculationMethod", "EXTERNAL_AMOUNT",
                                    "unitOfMeasure", "dot",
                                    "mandatory", false,
                                    "active", true))))
                    .andExpect(status().isCreated())
                    .andReturn();
            feeTypeId = mapper.readTree(ftRes.getResponse().getContentAsString()).path("id").asLong();

            // 2. Tạo hóa đơn DRAFT -> cư dân CHƯA nhận thông báo BILLING
            MvcResult draftRes = mvc.perform(post("/api/v1/invoices")
                            .header("Authorization", "Bearer " + accountant.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "unitId", unitId,
                                    "billingMonth", "2026-07",
                                    "dueDate", "2026-07-25",
                                    "lines", List.of(Map.of(
                                            "feeTypeId", feeTypeId,
                                            "externalAmount", 450000))))))
                    .andExpect(status().isCreated())
                    .andReturn();
            JsonNode draftJson = mapper.readTree(draftRes.getResponse().getContentAsString());
            invoiceId = draftJson.path("id").asLong();
            long invoiceLineId = draftJson.path("lines").get(0).path("id").asLong();

            mvc.perform(get("/api/v1/notifications/my")
                            .param("category", "BILLING")
                            .header("Authorization", "Bearer " + resident.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));

            // 3. Phát hành hóa đơn -> AFTER_COMMIT gửi 1 thông báo SYSTEM BILLING cho cư dân
            mvc.perform(post("/api/v1/invoices/{id}/issue", invoiceId)
                            .header("Authorization", "Bearer " + accountant.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ISSUED"));

            mvc.perform(get("/api/v1/notifications/my")
                            .param("category", "BILLING")
                            .header("Authorization", "Bearer " + resident.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.items[0].sourceType").value("SYSTEM"))
                    .andExpect(jsonPath("$.items[0].category").value("BILLING"))
                    .andExpect(jsonPath("$.items[0].referenceType").value("INVOICE"))
                    .andExpect(jsonPath("$.items[0].referenceId").value(invoiceId));

            // 4. Khách vãng lai nộp hộ tiền mặt cho dòng phí -> cư dân đứng tên hóa đơn vẫn nhận thông báo PAYMENT
            String payBody = mapper.writeValueAsString(Map.of(
                    "payerName", "Khach Nop Ho " + suffix,
                    "totalAmount", 450000,
                    "paymentMethod", "CASH",
                    "receipts", List.of(Map.of(
                            "purposeType", "FEE",
                            "invoiceLineId", invoiceLineId,
                            "amount", 450000))));
            String idemKey = "ntf-pay-" + suffix;

            MvcResult payRes = mvc.perform(post("/api/v1/payments")
                            .header("Authorization", "Bearer " + accountant.token())
                            .header("Idempotency-Key", idemKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payBody))
                    .andExpect(status().isCreated())
                    .andReturn();
            paymentId = mapper.readTree(payRes.getResponse().getContentAsString()).path("id").asLong();

            mvc.perform(get("/api/v1/notifications/my")
                            .param("category", "PAYMENT")
                            .header("Authorization", "Bearer " + resident.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.items[0].sourceType").value("SYSTEM"))
                    .andExpect(jsonPath("$.items[0].category").value("PAYMENT"))
                    .andExpect(jsonPath("$.items[*].referenceType", hasItem("PAYMENT")))
                    .andExpect(jsonPath("$.items[0].referenceId").value(paymentId));

            // 5. Replay cùng Idempotency-Key -> 200 OK và KHÔNG phát sinh thông báo PAYMENT thứ 2
            mvc.perform(post("/api/v1/payments")
                            .header("Authorization", "Bearer " + accountant.token())
                            .header("Idempotency-Key", idemKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(paymentId));

            mvc.perform(get("/api/v1/notifications/my")
                            .param("category", "PAYMENT")
                            .header("Authorization", "Bearer " + resident.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        } finally {
            cleanup(accountIds, personIds, unitId, feeTypeId, invoiceId, paymentId);
        }
    }

    private void cleanup(
            List<Long> accountIds,
            List<Long> personIds,
            Long unitId,
            Long feeTypeId,
            Long invoiceId,
            Long paymentId) {
        List<Long> messageIds = new ArrayList<>();
        if (invoiceId != null) {
            messageIds.addAll(jdbc.queryForList(
                    "SELECT message_id FROM notification_message WHERE reference_type = 'INVOICE' AND reference_id = ?",
                    Long.class,
                    invoiceId));
        }
        if (paymentId != null) {
            messageIds.addAll(jdbc.queryForList(
                    "SELECT message_id FROM notification_message WHERE reference_type = 'PAYMENT' AND reference_id = ?",
                    Long.class,
                    paymentId));
        }
        for (Long messageId : messageIds) {
            jdbc.update("DELETE FROM notification_recipient WHERE message_id = ?", messageId);
            jdbc.update("DELETE FROM notification_message_target WHERE message_id = ?", messageId);
            jdbc.update("DELETE FROM notification_message WHERE message_id = ?", messageId);
        }
        for (Long accountId : accountIds) {
            jdbc.update("DELETE FROM notification_recipient WHERE recipient_account_id = ?", accountId);
        }
        if (paymentId != null) {
            jdbc.update("DELETE FROM receipt WHERE payment_id = ?", paymentId);
            jdbc.update("DELETE FROM payment WHERE payment_id = ?", paymentId);
        }
        if (invoiceId != null) {
            List<Long> prIds = jdbc.queryForList(
                    "SELECT DISTINCT request_id FROM payment_request_item WHERE invoice_id = ?",
                    Long.class,
                    invoiceId);
            for (Long prId : prIds) {
                jdbc.update("DELETE FROM payment_request WHERE request_id = ?", prId);
            }
            jdbc.update("DELETE FROM invoice_line WHERE invoice_id = ?", invoiceId);
            jdbc.update("DELETE FROM invoice WHERE invoice_id = ?", invoiceId);
        }
        if (feeTypeId != null) {
            jdbc.update("DELETE FROM fee_type WHERE fee_type_id = ?", feeTypeId);
        }
        if (unitId != null) {
            jdbc.update("DELETE FROM billing_responsibility WHERE unit_id = ?", unitId);
            jdbc.update("DELETE FROM unit_ownership WHERE unit_id = ?", unitId);
            jdbc.update("DELETE FROM unit WHERE unit_id = ?", unitId);
        }
        for (Long accountId : accountIds) {
            jdbc.update("DELETE FROM refresh_token WHERE account_id = ?", accountId);
            jdbc.update("DELETE FROM audit_log WHERE actor_account_id = ?", accountId);
            jdbc.update("DELETE FROM user_role WHERE account_id = ?", accountId);
            jdbc.update("DELETE FROM user_account WHERE account_id = ?", accountId);
        }
        for (Long personId : personIds) {
            jdbc.update("DELETE FROM person WHERE person_id = ?", personId);
        }
    }

    private TestActor createActiveUserAndLogin(
            String roleCode, String suffix, List<Long> accountIds, List<Long> personIds)
            throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String username = "ntf_" + roleCode.toLowerCase() + "_" + suffix + "_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
        long personId = insertAndGetId(SQL_INSERT_PERSON, "User " + shortId);
        personIds.add(personId);
        long accountId = insertAndGetId(
                SQL_INSERT_ACTIVE_ACCOUNT, personId, username, passwordEncoder.encode(password));
        accountIds.add(accountId);
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);

        MvcResult res = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andReturn();
        assertEquals(200, res.getResponse().getStatus());
        String token = mapper.readTree(res.getResponse().getContentAsString()).path("accessToken").asText();
        return new TestActor(personId, accountId, token);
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

    private record TestActor(long personId, long accountId, String token) {}
}

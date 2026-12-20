package com.project.bluemoon.collection.service;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
class CollectionMySqlIntegrationTest {
    private static final String SQL_INSERT_PERSON = loadSql("collection/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("collection/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("collection/insert_user_role.sql");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void recordFeePaymentsPartialFullReplayConflictOverpayAndVoid() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long ownerId = createPerson(managerToken, "Owner Col " + suffix);
        InvoiceLineFixture fixture = createIssuedInvoice(
                managerToken, accountantToken, ownerId, "COL-" + suffix, "2026-06", 500000);

        // 1. Thu đợt 1 (tiền mặt, nộp thay vãng lai): 200.000 / 500.000 -> PARTIALLY_PAID
        String firstBody = mapper.writeValueAsString(Map.of(
                "payerName", "Nguyen Thi Thu Ho",
                "totalAmount", 200000,
                "paymentMethod", "CASH",
                "receivedAt", "2026-06-10T03:00:00Z",
                "receipts", List.of(Map.of(
                        "purposeType", "FEE",
                        "invoiceLineId", fixture.lineId(),
                        "amount", 200000))));

        MvcResult pay1Res = mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "fee-pay-1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.payerNameSnapshot").value("Nguyen Thi Thu Ho"))
                .andReturn();
        long pay1Id = mapper.readTree(pay1Res.getResponse().getContentAsString()).path("id").asLong();

        // 2. Replay cùng Idempotency-Key & payload -> 200 OK trả lại pay1Id, không tăng paid_amount
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "fee-pay-1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pay1Id));

        // 3. Cùng Idempotency-Key nhưng payload khác -> 409 IDEMPOTENCY_KEY_CONFLICT
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "fee-pay-1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerName", "Khac So Tien",
                                "totalAmount", 250000,
                                "paymentMethod", "CASH",
                                "receipts", List.of(Map.of(
                                        "purposeType", "FEE",
                                        "invoiceLineId", fixture.lineId(),
                                        "amount", 250000))))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(CollectionErrors.IDEMPOTENCY_KEY_CONFLICT));

        mvc.perform(get("/api/v1/invoices/{id}", fixture.invoiceId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.totalPaidAmount").value(200000))
                .andExpect(jsonPath("$.remainingAmount").value(300000));

        // 4. Thu đợt 2 (chuyển khoản): 300.000 -> PAID
        MvcResult pay2Res = mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "fee-pay-2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerPersonId", ownerId,
                                "totalAmount", 300000,
                                "paymentMethod", "BANK_TRANSFER",
                                "bankReference", "FT-" + suffix,
                                "receivedAt", "2026-06-12T04:00:00Z",
                                "receipts", List.of(Map.of(
                                        "purposeType", "FEE",
                                        "invoiceLineId", fixture.lineId(),
                                        "amount", 300000))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payerNameSnapshot").value("Owner Col " + suffix))
                .andReturn();
        long pay2Id = mapper.readTree(pay2Res.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get("/api/v1/invoices/{id}", fixture.invoiceId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.remainingAmount").value(0));

        // 5. Thu vượt nợ -> 409 PAYMENT_EXCEEDS_REMAINING_DEBT
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "fee-pay-over-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerName", "Thu Du",
                                "totalAmount", 10000,
                                "paymentMethod", "CASH",
                                "receipts", List.of(Map.of(
                                        "purposeType", "FEE",
                                        "invoiceLineId", fixture.lineId(),
                                        "amount", 10000))))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_EXCEEDS_REMAINING_DEBT"));

        // 6. VOID giao dịch đợt 2 -> hóa đơn quay lại PARTIALLY_PAID; VOID lần 2 -> 409 PAYMENT_ALREADY_VOIDED
        mvc.perform(post("/api/v1/payments/{id}/void", pay2Id)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Hạch toán nhầm số tiền\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOIDED"));

        mvc.perform(get("/api/v1/invoices/{id}", fixture.invoiceId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.totalPaidAmount").value(200000));

        mvc.perform(post("/api/v1/payments/{id}/void", pay2Id)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"VOID lần 2\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(CollectionErrors.PAYMENT_ALREADY_VOIDED));
    }

    @Test
    void manualBankTransferRejectsADifferentPaymentWithTheSameReference() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createActiveUserAndLogin("MANAGER", suffix);
        String accountant = createActiveUserAndLogin("ACCOUNTANT", suffix);
        long person = createPerson(manager, "Manual bank transfer " + suffix);
        InvoiceLineFixture fixture = createIssuedInvoice(manager, accountant, person, "BT-" + suffix, "2026-07", 100000);
        String reference = "FT-" + suffix;
        var first = Map.of("payerPersonId", person, "totalAmount", 20000, "paymentMethod", "BANK_TRANSFER",
                "bankReference", reference, "receipts", List.of(Map.of(
                        "purposeType", "FEE", "invoiceLineId", fixture.lineId(), "amount", 20000)));
        var duplicate = new HashMap<>(first);
        duplicate.put("bankReference", " " + reference.toLowerCase(Locale.ROOT) + " ");
        mvc.perform(post("/api/v1/payments").header("Authorization", "Bearer " + accountant)
                        .header("Idempotency-Key", "manual-1-" + suffix).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(first)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/payments").header("Authorization", "Bearer " + accountant)
                        .header("Idempotency-Key", "manual-1-" + suffix).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(first)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/payments").header("Authorization", "Bearer " + accountant)
                        .header("Idempotency-Key", "manual-2-" + suffix).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(duplicate)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("BANK_REFERENCE_EXISTS"));
    }

    @Test
    void recordMixedFeeAndContributionPaymentRejectsDraftCampaignAndVoidsCleanly() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long headPersonId = createPerson(managerToken, "Chu Ho " + suffix);
        long householdId = createHousehold(managerToken, "HH-" + suffix, headPersonId, "2026-01-01");
        long openCampaignId = createCampaign(
                managerToken, "OPEN_" + suffix, "2026-01-01", "2026-12-31", true);
        long draftCampaignId = createCampaign(
                managerToken, "DRAFT_" + suffix, "2026-01-01", "2026-12-31", false);
        InvoiceLineFixture fixture = createIssuedInvoice(
                managerToken, accountantToken, headPersonId, "MIX-" + suffix, "2026-07", 100000);

        // Đợt DRAFT chưa mở -> 409 CAMPAIGN_STATUS_NOT_OPEN
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "mix-draft-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerPersonId", headPersonId,
                                "totalAmount", 50000,
                                "paymentMethod", "CASH",
                                "receivedAt", "2026-06-15T10:00:00Z",
                                "receipts", List.of(Map.of(
                                        "purposeType", "CONTRIBUTION",
                                        "campaignId", draftCampaignId,
                                        "householdId", householdId,
                                        "amount", 50000))))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CAMPAIGN_STATUS_NOT_OPEN"));

        // Thanh toán hỗn hợp 1 FEE (100k) + 1 CONTRIBUTION (50k) = 150k
        MvcResult mixRes = mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "mix-ok-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerPersonId", headPersonId,
                                "totalAmount", 150000,
                                "paymentMethod", "CASH",
                                "receivedAt", "2026-06-15T10:00:00Z",
                                "receipts", List.of(
                                        Map.of("purposeType", "FEE", "invoiceLineId", fixture.lineId(), "amount", 100000),
                                        Map.of("purposeType", "CONTRIBUTION",
                                                "campaignId", openCampaignId,
                                                "householdId", householdId,
                                                "amount", 50000))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payerNameSnapshot").value("Chu Ho " + suffix))
                .andExpect(jsonPath("$.receipts.length()").value(2))
                .andReturn();
        long mixPaymentId = mapper.readTree(mixRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get("/api/v1/invoices/{id}", fixture.invoiceId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        // VOID giao dịch hỗn hợp đảo paid_amount của phần FEE về 0 (UNPAID)
        mvc.perform(post("/api/v1/payments/{id}/void", mixPaymentId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Nhập nhầm hộ đóng góp\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOIDED"));

        mvc.perform(get("/api/v1/invoices/{id}", fixture.invoiceId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.totalPaidAmount").value(0));
    }

    private InvoiceLineFixture createIssuedInvoice(
            String managerToken,
            String accountantToken,
            long ownerId,
            String codeSuffix,
            String billingMonth,
            int amount)
            throws Exception {
        MvcResult unitRes = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitCode", codeSuffix,
                                "floorNumber", 1,
                                "unitType", "APARTMENT",
                                "billableAreaM2", new BigDecimal("60.00")))))
                .andReturn();
        assertEquals(201, unitRes.getResponse().getStatus());
        long unitId = mapper.readTree(unitRes.getResponse().getContentAsString()).path("id").asLong();

        assertEquals(200, mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                        .header("Authorization", "Bearer " + managerToken))
                .andReturn().getResponse().getStatus());

        MvcResult ownRes = mvc.perform(post("/api/v1/units/{id}/ownerships", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "ownerPersonId", ownerId,
                                "sharePercentage", new BigDecimal("100.00"),
                                "validFrom", "2026-01-01"))))
                .andReturn();
        assertEquals(201, ownRes.getResponse().getStatus());
        long ownershipId = mapper.readTree(ownRes.getResponse().getContentAsString()).path("id").asLong();

        assertEquals(201, mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "responsiblePersonId", ownerId,
                                "responsibilityType", "OWNER",
                                "ownershipId", ownershipId,
                                "validFrom", "2026-01-01",
                                "evidenceRef", "HD-" + codeSuffix))))
                .andReturn().getResponse().getStatus());

        MvcResult feeRes = mvc.perform(post("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "feeCode", "EXT_" + codeSuffix,
                                "feeName", "Phí " + codeSuffix,
                                "calculationMethod", "EXTERNAL_AMOUNT",
                                "unitOfMeasure", "đợt",
                                "mandatory", false,
                                "active", true))))
                .andReturn();
        assertEquals(201, feeRes.getResponse().getStatus());
        long feeTypeId = mapper.readTree(feeRes.getResponse().getContentAsString()).path("id").asLong();

        MvcResult invRes = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "billingMonth", billingMonth,
                                "dueDate", billingMonth + "-25",
                                "lines", List.of(Map.of("feeTypeId", feeTypeId, "externalAmount", amount))))))
                .andReturn();
        assertEquals(201, invRes.getResponse().getStatus());
        JsonNode invNode = mapper.readTree(invRes.getResponse().getContentAsString());
        long invoiceId = invNode.path("id").asLong();
        long lineId = invNode.path("lines").get(0).path("id").asLong();

        assertEquals(200, mvc.perform(post("/api/v1/invoices/{id}/issue", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andReturn().getResponse().getStatus());
        return new InvoiceLineFixture(invoiceId, lineId);
    }

    private long createHousehold(String managerToken, String code, long headPersonId, String validFrom)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "householdCode", code,
                                "headPersonId", headPersonId,
                                "validFrom", validFrom))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private long createCampaign(
            String managerToken, String code, String startsOn, String endsOn, boolean open)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "campaignCode", code,
                                "campaignName", "Campaign " + code,
                                "description", "Integration test",
                                "startsOn", startsOn,
                                "endsOn", endsOn))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
        long campaignId = mapper.readTree(res.getResponse().getContentAsString()).path("campaignId").asLong();
        if (open) {
            assertEquals(200, mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", campaignId)
                            .header("Authorization", "Bearer " + managerToken))
                    .andReturn().getResponse().getStatus());
        }
        return campaignId;
    }

    private String createActiveUserAndLogin(String roleCode, String suffix) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String username = "cm_" + roleCode.toLowerCase() + "_" + suffix + "_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
        long personId = insertAndGetId(SQL_INSERT_PERSON, "User " + shortId);
        long accountId = insertAndGetId(
                SQL_INSERT_ACTIVE_ACCOUNT, personId, username, passwordEncoder.encode(password));
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);

        MvcResult res = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andReturn();
        assertEquals(200, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("accessToken").asText();
    }

    private long createPerson(String managerToken, String fullName) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("fullName", fullName))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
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

    private record InvoiceLineFixture(long invoiceId, long lineId) {}
}

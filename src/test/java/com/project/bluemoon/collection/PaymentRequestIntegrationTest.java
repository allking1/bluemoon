package com.project.bluemoon.collection;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.shared.time.TimeConstants;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentRequestIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void issuingInvoiceAutoGeneratesQrResidentSubmitsAndAccountantApproves() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createAccountAndLogin("MANAGER", null, suffix);
        String accountantToken = createAccountAndLogin("ACCOUNTANT", null, suffix);

        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long ownerId = createPerson(managerToken, "Resident QR " + suffix);
        long otherPersonId = createPerson(managerToken, "Other QR " + suffix);
        String residentToken = createAccountAndLogin("USER", ownerId, suffix + "R");
        String otherToken = createAccountAndLogin("USER", otherPersonId, suffix + "X");

        long unitId = createActiveUnit(managerToken, "QR-" + suffix, "APARTMENT", "70.00");
        setupOwnershipAndResponsibility(managerToken, unitId, ownerId, today);
        long feeTypeId = createExternalFeeType(managerToken, "FTQR-" + suffix);
        long[] inv = createIssuedInvoice(accountantToken, unitId, feeTypeId, today, 500000);
        long invoiceId = inv[0];
        long lineId = inv[1];

        // 1. Issuing an invoice auto-creates a PENDING VietQR payment request with valid EMVCo payload
        MvcResult autoRes = mvc.perform(get("/api/v1/payment-requests/by-invoice/{id}", invoiceId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(500000))
                .andExpect(jsonPath("$.bankInfo.bankBin").isNotEmpty())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].purposeType").value("FEE"))
                .andExpect(jsonPath("$.items[0].invoiceLineId").value(lineId))
                .andReturn();
        JsonNode autoNode = mapper.readTree(autoRes.getResponse().getContentAsString());
        long autoReqId = autoNode.path("id").asLong();
        String qrPayload = autoNode.path("qrPayload").asText();
        assertTrue(qrPayload.startsWith("000201010212"));
        assertTrue(qrPayload.contains("5406500000"));
        assertTrue(qrPayload.contains("6304"));

        // 2. Other resident cannot view invoice payment request (L-07 -> 403)
        mvc.perform(get("/api/v1/payment-requests/by-invoice/{id}", invoiceId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden());

        // 3. Repeated POST /by-invoice/{id} is idempotent and returns the same open request
        mvc.perform(post("/api/v1/payment-requests/by-invoice/{id}", invoiceId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(autoReqId));

        // 4. Partial cash payment (200k) -> POST /by-invoice/{id} cancels stale 500k QR and generates fresh 300k QR
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountantToken)
                        .header("Idempotency-Key", "CASH-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerPersonId", ownerId,
                                "totalAmount", 200000,
                                "paymentMethod", "CASH",
                                "receivedAt", today.atStartOfDay(TimeConstants.BUSINESS_ZONE).toInstant().toString(),
                                "receipts", List.of(Map.of(
                                        "purposeType", "FEE",
                                        "invoiceLineId", lineId,
                                        "amount", 200000))))))
                .andExpect(status().isCreated());

        MvcResult regenRes = mvc.perform(post("/api/v1/payment-requests/by-invoice/{id}", invoiceId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(300000))
                .andReturn();
        long regenReqId = mapper.readTree(regenRes.getResponse().getContentAsString()).path("id").asLong();
        assertNotEquals(autoReqId, regenReqId);

        mvc.perform(get("/api/v1/payment-requests/{id}", autoReqId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // 5. Resident submits transfer for 300k; cannot approve or cancel (403)
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", regenReqId)
                        .header("Authorization", "Bearer " + residentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "bankReference", "FT" + suffix,
                                "note", "Da chuyen du 300k"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.residentBankRef").value("FT" + suffix));

        mvc.perform(post("/api/v1/payment-requests/{id}/approve", regenReqId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/payment-requests/{id}/cancel", regenReqId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isForbidden());

        // 6. Accountant approves -> real BANK_TRANSFER Payment + Receipt created, invoice remaining = 0
        MvcResult approveRes = mvc.perform(post("/api/v1/payment-requests/{id}/approve", regenReqId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "bankReference", "BANK-" + suffix,
                                "note", "Khop sao ke"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedPaymentId").isNumber())
                .andReturn();
        long paymentId = mapper.readTree(approveRes.getResponse().getContentAsString())
                .path("approvedPaymentId").asLong();

        mvc.perform(get("/api/v1/payments/{id}", paymentId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.totalAmount").value(300000))
                .andExpect(jsonPath("$.receipts", hasSize(1)));

        mvc.perform(get("/api/v1/invoices/{id}", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaidAmount").value(500000))
                .andExpect(jsonPath("$.remainingAmount").value(0));

        Integer receiptCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM receipt WHERE payment_id = ?", Integer.class, paymentId);
        assertEquals(1, receiptCount);
    }

    @Test
    void campaignQrAndInvoiceCancelLifecycle() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountantToken = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");

        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long ownerId = createPerson(managerToken, "Resident C " + suffix);
        String residentToken = createAccountAndLogin("USER", ownerId, suffix + "R");

        long hhId = createHousehold(managerToken, "HHC-" + suffix, ownerId, today.minusMonths(2).toString());
        long campaignId = createOpenCampaign(managerToken, "CAMPC-" + suffix, today.minusDays(2), today.plusDays(10));

        // 1. Resident creates voluntary contribution VietQR for own active household
        MvcResult campQrRes = mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaignId)
                        .header("Authorization", "Bearer " + residentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("amount", 150000))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(150000))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].purposeType").value("CONTRIBUTION"))
                .andExpect(jsonPath("$.items[0].campaignId").value(campaignId))
                .andExpect(jsonPath("$.items[0].householdId").value(hhId))
                .andReturn();
        long campReqId = mapper.readTree(campQrRes.getResponse().getContentAsString()).path("id").asLong();

        // Accountant rejects with reason
        mvc.perform(post("/api/v1/payment-requests/{id}/reject", campReqId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("reason", "Chua nhan duoc tien"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewReason").value("Chua nhan duoc tien"));

        // 2. Cancelling an issued invoice auto-cancels its open auto-generated QR request
        long unitId = createActiveUnit(managerToken, "QRC-" + suffix, "APARTMENT", "60.00");
        setupOwnershipAndResponsibility(managerToken, unitId, ownerId, today);
        long feeTypeId = createExternalFeeType(managerToken, "FTQRC-" + suffix);
        long[] inv = createIssuedInvoice(accountantToken, unitId, feeTypeId, today, 400000);
        long invoiceId = inv[0];

        MvcResult autoRes = mvc.perform(get("/api/v1/payment-requests/by-invoice/{id}", invoiceId)
                        .header("Authorization", "Bearer " + residentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long autoReqId = mapper.readTree(autoRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(post("/api/v1/invoices/{id}/cancel", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("reason", "Sai so lieu"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(get("/api/v1/payment-requests/{id}", autoReqId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void settlesPreviouslyCreatedQrAtClosureAndRejectsLateReceiptAndNewCollections() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        long personId = createPerson(manager, "QR settlement " + suffix);
        String resident = createAccountAndLogin("USER", personId, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long householdId = createHousehold(manager, "H-QRS-" + suffix, personId, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QRS-" + suffix, today.minusDays(2), today.plusDays(3));
        long otherCampaign = createOpenCampaign(manager, "QRO-" + suffix, today.minusDays(2), today.plusDays(3));
        long timely = createContributionQr(resident, campaign);
        long late = createContributionQr(resident, campaign);
        long pending = createContributionQr(resident, campaign);
        long other = createContributionQr(resident, otherCampaign);
        for (long requestId : List.of(timely, late, other)) {
            mvc.perform(post("/api/v1/payment-requests/{id}/submit", requestId)
                            .header("Authorization", "Bearer " + resident))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SUBMITTED"));
        }
        mvc.perform(get("/api/v1/payment-requests").param("campaignId", String.valueOf(campaign))
                        .param("status", "SUBMITTED").param("size", "1")
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].id").value(late));
        mvc.perform(get("/api/v1/payment-requests").param("campaignId", String.valueOf(campaign))
                        .param("status", "PENDING").param("size", "1")
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(pending));

        var closed = mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", campaign)
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk()).andReturn();
        Instant closedAt = Instant.parse(mapper.readTree(closed.getResponse().getContentAsString())
                .path("closedAt").asText());
        var approved = mvc.perform(post("/api/v1/payment-requests/{id}/approve", timely)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("receivedAt", closedAt.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andReturn();
        long paymentId = mapper.readTree(approved.getResponse().getContentAsString()).path("approvedPaymentId").asLong();
        mvc.perform(get("/api/v1/payments/{id}", paymentId).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receipts[0].purposeType").value("CONTRIBUTION"))
                .andExpect(jsonPath("$.receipts[0].campaignId").value(campaign))
                .andExpect(jsonPath("$.receipts[0].householdId").value(householdId))
                .andExpect(jsonPath("$.receipts[0].amount").value(50000));

        mvc.perform(post("/api/v1/payment-requests/{id}/approve", late)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("receivedAt", closedAt.plusNanos(1_000).toString()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CAMPAIGN_CLOSED_BEFORE_RECEIPT"));
        mvc.perform(get("/api/v1/payment-requests/{id}", late).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.approvedPaymentId").isEmpty());
        mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":50000}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CAMPAIGN_STATUS_NOT_OPEN"));
        mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountant)
                        .header("Idempotency-Key", "QR-MANUAL-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerPersonId", personId, "totalAmount", 50000, "paymentMethod", "CASH",
                                "receivedAt", closedAt.toString(), "receipts", List.of(Map.of(
                                        "purposeType", "CONTRIBUTION", "campaignId", campaign,
                                        "householdId", householdId, "amount", 50000))))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CAMPAIGN_STATUS_NOT_OPEN"));
    }

    private long createContributionQr(String resident, long campaign) throws Exception {
        var result = mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":50000}"))
                .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
    }

    private void setupOwnershipAndResponsibility(
            String managerToken, long unitId, long ownerId, LocalDate today) throws Exception {
        MvcResult ownRes = mvc.perform(post("/api/v1/units/{id}/ownerships", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "ownerPersonId", ownerId,
                                "sharePercentage", 100,
                                "validFrom", today.minusMonths(3).toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        long ownershipId = mapper.readTree(ownRes.getResponse().getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "responsiblePersonId", ownerId,
                                "responsibilityType", "OWNER",
                                "ownershipId", ownershipId,
                                "validFrom", today.minusMonths(3).toString()))))
                .andExpect(status().isCreated());
    }

    private long createPerson(String token, String fullName) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("fullName", fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private long createActiveUnit(String token, String code, String type, String area) throws Exception {
        MvcResult createRes = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitCode", code,
                                "floorNumber", 3,
                                "unitType", type,
                                "billableAreaM2", area))))
                .andExpect(status().isCreated())
                .andReturn();
        long id = mapper.readTree(createRes.getResponse().getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/v1/units/{id}/activate", id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return id;
    }

    private long createExternalFeeType(String token, String code) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "feeCode", code,
                                "feeName", "Phi thu " + code,
                                "calculationMethod", "EXTERNAL_AMOUNT",
                                "unitOfMeasure", "ky",
                                "mandatory", false,
                                "active", true))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private long[] createIssuedInvoice(
            String accountantToken, long unitId, long feeTypeId, LocalDate today, long amount) throws Exception {
        String month = String.format("%04d-%02d", today.getYear(), today.getMonthValue());
        MvcResult res = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "billingMonth", month,
                                "dueDate", today.plusDays(15).toString(),
                                "lines", List.of(Map.of(
                                        "feeTypeId", feeTypeId,
                                        "externalAmount", amount,
                                        "description", "Phi dich vu QR"))))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode inv = mapper.readTree(res.getResponse().getContentAsString());
        long invoiceId = inv.path("id").asLong();
        long lineId = inv.path("lines").get(0).path("id").asLong();
        mvc.perform(post("/api/v1/invoices/{id}/issue", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        return new long[] {invoiceId, lineId};
    }

    private long createHousehold(String token, String code, long headPersonId, String validFrom) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "householdCode", code,
                                "headPersonId", headPersonId,
                                "validFrom", validFrom))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private long createOpenCampaign(String token, String code, LocalDate startsOn, LocalDate endsOn) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "campaignCode", code,
                                "campaignName", "Quy tu thien " + code,
                                "startsOn", startsOn.toString(),
                                "endsOn", endsOn.toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        long id = mapper.readTree(res.getResponse().getContentAsString()).path("campaignId").asLong();
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return id;
    }

    private String createAccountAndLogin(String roleCode, Long personId, String suffix) throws Exception {
        String username = "pr_" + roleCode.toLowerCase() + "_" + suffix.toLowerCase();
        String rawPw = "TestPass@123";
        String hash = passwordEncoder.encode(rawPw);

        long resolvedPersonId;
        if (personId == null) {
            GeneratedKeyHolder pkh = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO person (full_name, version, created_at) VALUES (?, 0, UTC_TIMESTAMP(6))",
                        Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, "Staff " + roleCode + " " + suffix);
                return ps;
            }, pkh);
            resolvedPersonId = Objects.requireNonNull(pkh.getKey()).longValue();
        } else {
            resolvedPersonId = personId;
        }

        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO user_account (username, password, person_id, status, failed_login_count, credentials_version, version, created_at) "
                            + "VALUES (?, ?, ?, 'ACTIVE', 0, 0, 0, UTC_TIMESTAMP(6))",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, hash);
            ps.setLong(3, resolvedPersonId);
            return ps;
        }, kh);
        long accountId = Objects.requireNonNull(kh.getKey()).longValue();
        jdbc.update(
                "INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at) "
                        + "SELECT ?, role_id, NULL, UTC_TIMESTAMP(6) FROM app_role WHERE role_code = ?",
                accountId, roleCode);

        MvcResult loginRes = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("username", username, "password", rawPw))))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(loginRes.getResponse().getContentAsString()).path("accessToken").asText();
    }
}

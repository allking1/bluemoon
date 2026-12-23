package com.project.bluemoon.collection;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.shared.time.TimeConstants;
import jakarta.persistence.EntityManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentRequestIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate transactions;

    private final List<Long> cleanupAccounts = new ArrayList<>();
    private final List<Long> cleanupPersons = new ArrayList<>();
    private final List<Long> cleanupHouseholds = new ArrayList<>();
    private final List<Long> cleanupCampaigns = new ArrayList<>();
    private final List<Long> cleanupUnits = new ArrayList<>();
    private final List<Long> cleanupFeeTypes = new ArrayList<>();
    private final List<Long> cleanupInvoices = new ArrayList<>();
    private final List<Long> cleanupRequests = new ArrayList<>();
    private final List<Long> cleanupPayments = new ArrayList<>();

    @AfterEach
    void cleanupCommittedFixtures() {
        try {
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
                return;
            }
            if (!cleanupRequests.isEmpty()) {
                String inReqs = placeholders(cleanupRequests.size());
                jdbc.update("DELETE FROM notification_recipient WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'PAYMENT_REQUEST' AND reference_id IN (" + inReqs + "))",
                        cleanupRequests.toArray());
                jdbc.update("DELETE FROM notification_message_target WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'PAYMENT_REQUEST' AND reference_id IN (" + inReqs + "))",
                        cleanupRequests.toArray());
                jdbc.update("DELETE FROM notification_message WHERE reference_type = 'PAYMENT_REQUEST' AND reference_id IN (" + inReqs + ")",
                        cleanupRequests.toArray());
                jdbc.update("DELETE FROM payment_request_item WHERE request_id IN (" + inReqs + ")",
                        cleanupRequests.toArray());
                jdbc.update("DELETE FROM payment_request WHERE request_id IN (" + inReqs + ")",
                        cleanupRequests.toArray());
            }
            if (!cleanupInvoices.isEmpty()) {
                String inInvoices = placeholders(cleanupInvoices.size());
                jdbc.update("DELETE FROM notification_recipient WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'INVOICE' AND reference_id IN (" + inInvoices + "))",
                        cleanupInvoices.toArray());
                jdbc.update("DELETE FROM notification_message_target WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'INVOICE' AND reference_id IN (" + inInvoices + "))",
                        cleanupInvoices.toArray());
                jdbc.update("DELETE FROM notification_message WHERE reference_type = 'INVOICE' AND reference_id IN (" + inInvoices + ")",
                        cleanupInvoices.toArray());
                jdbc.update("DELETE FROM payment_request_item WHERE invoice_id IN (" + inInvoices + ")",
                        cleanupInvoices.toArray());
            }
            if (!cleanupPayments.isEmpty()) {
                String inPayments = placeholders(cleanupPayments.size());
                jdbc.update("DELETE FROM notification_recipient WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'PAYMENT' AND reference_id IN (" + inPayments + "))",
                        cleanupPayments.toArray());
                jdbc.update("DELETE FROM notification_message_target WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'PAYMENT' AND reference_id IN (" + inPayments + "))",
                        cleanupPayments.toArray());
                jdbc.update("DELETE FROM notification_message WHERE reference_type = 'PAYMENT' AND reference_id IN (" + inPayments + ")",
                        cleanupPayments.toArray());
            }
            if (!cleanupCampaigns.isEmpty()) {
                String inCampaigns = placeholders(cleanupCampaigns.size());
                jdbc.update("DELETE FROM payment_request_item WHERE campaign_id IN (" + inCampaigns + ")",
                        cleanupCampaigns.toArray());
            }
            if (!cleanupAccounts.isEmpty()) {
                String inAccounts = placeholders(cleanupAccounts.size());
                jdbc.update("DELETE FROM payment_request_item WHERE request_id IN (SELECT request_id FROM payment_request WHERE requester_account_id IN (" + inAccounts + "))",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM payment_request WHERE requester_account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
            }
            if (!cleanupPayments.isEmpty()) {
                String inPayments = placeholders(cleanupPayments.size());
                jdbc.update("DELETE FROM receipt WHERE payment_id IN (" + inPayments + ")",
                        cleanupPayments.toArray());
                jdbc.update("DELETE FROM payment WHERE payment_id IN (" + inPayments + ")",
                        cleanupPayments.toArray());
            }
            if (!cleanupCampaigns.isEmpty()) {
                String inCampaigns = placeholders(cleanupCampaigns.size());
                jdbc.update("DELETE FROM receipt WHERE campaign_id IN (" + inCampaigns + ")",
                        cleanupCampaigns.toArray());
            }
            if (!cleanupInvoices.isEmpty()) {
                String inInvoices = placeholders(cleanupInvoices.size());
                jdbc.update("DELETE FROM receipt WHERE invoice_line_id IN (SELECT invoice_line_id FROM invoice_line WHERE invoice_id IN (" + inInvoices + "))",
                        cleanupInvoices.toArray());
                jdbc.update("DELETE FROM invoice_line WHERE invoice_id IN (" + inInvoices + ")",
                        cleanupInvoices.toArray());
                jdbc.update("DELETE FROM invoice WHERE invoice_id IN (" + inInvoices + ")",
                        cleanupInvoices.toArray());
            }
            if (!cleanupAccounts.isEmpty()) {
                String inAccounts = placeholders(cleanupAccounts.size());
                jdbc.update("DELETE FROM receipt WHERE payment_id IN (SELECT payment_id FROM payment WHERE recorded_by_account_id IN (" + inAccounts + "))",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM payment WHERE recorded_by_account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
            }
            if (!cleanupFeeTypes.isEmpty()) {
                String inFeeTypes = placeholders(cleanupFeeTypes.size());
                jdbc.update("DELETE FROM fee_type WHERE fee_type_id IN (" + inFeeTypes + ")",
                        cleanupFeeTypes.toArray());
            }
            if (!cleanupUnits.isEmpty()) {
                String inUnits = placeholders(cleanupUnits.size());
                jdbc.update("DELETE FROM billing_responsibility WHERE unit_id IN (" + inUnits + ")",
                        cleanupUnits.toArray());
                jdbc.update("DELETE FROM unit_ownership WHERE unit_id IN (" + inUnits + ")",
                        cleanupUnits.toArray());
                jdbc.update("DELETE FROM unit WHERE unit_id IN (" + inUnits + ")",
                        cleanupUnits.toArray());
            }
            if (!cleanupCampaigns.isEmpty()) {
                String inCampaigns = placeholders(cleanupCampaigns.size());
                jdbc.update("DELETE FROM notification_recipient WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'CONTRIBUTION_CAMPAIGN' AND reference_id IN (" + inCampaigns + "))",
                        cleanupCampaigns.toArray());
                jdbc.update("DELETE FROM notification_message_target WHERE message_id IN (SELECT message_id FROM notification_message WHERE reference_type = 'CONTRIBUTION_CAMPAIGN' AND reference_id IN (" + inCampaigns + "))",
                        cleanupCampaigns.toArray());
                jdbc.update("DELETE FROM notification_message WHERE reference_type = 'CONTRIBUTION_CAMPAIGN' AND reference_id IN (" + inCampaigns + ")",
                        cleanupCampaigns.toArray());
                jdbc.update("DELETE FROM contribution_campaign WHERE campaign_id IN (" + inCampaigns + ")",
                        cleanupCampaigns.toArray());
            }
            if (!cleanupHouseholds.isEmpty()) {
                String inHouseholds = placeholders(cleanupHouseholds.size());
                jdbc.update("DELETE FROM household_membership WHERE household_id IN (" + inHouseholds + ")",
                        cleanupHouseholds.toArray());
                jdbc.update("DELETE FROM household WHERE household_id IN (" + inHouseholds + ")",
                        cleanupHouseholds.toArray());
            }
            if (!cleanupAccounts.isEmpty()) {
                String inAccounts = placeholders(cleanupAccounts.size());
                jdbc.update("DELETE FROM notification_recipient WHERE recipient_account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM notification_message_target WHERE message_id IN (SELECT message_id FROM notification_message WHERE created_by_account_id IN (" + inAccounts + "))",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM notification_recipient WHERE message_id IN (SELECT message_id FROM notification_message WHERE created_by_account_id IN (" + inAccounts + "))",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM notification_message WHERE created_by_account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM refresh_token WHERE account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM audit_log WHERE actor_account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM user_role WHERE account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
                jdbc.update("DELETE FROM user_account WHERE account_id IN (" + inAccounts + ")",
                        cleanupAccounts.toArray());
            }
            if (!cleanupPersons.isEmpty()) {
                String inPersons = placeholders(cleanupPersons.size());
                jdbc.update("DELETE FROM person WHERE person_id IN (" + inPersons + ")",
                        cleanupPersons.toArray());
            }
        } finally {
            cleanupAccounts.clear();
            cleanupPersons.clear();
            cleanupHouseholds.clear();
            cleanupCampaigns.clear();
            cleanupUnits.clear();
            cleanupFeeTypes.clear();
            cleanupInvoices.clear();
            cleanupRequests.clear();
            cleanupPayments.clear();
        }
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    @Test
    @Transactional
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
    @Transactional
    void contributionQrExpiresAtCampaignDeadlineAndCanBeReportedAfterManualClose() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        long personId = createPerson(manager, "QR deadline " + suffix);
        String resident = createAccountAndLogin("USER", personId, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        LocalDate endsOn = today.plusDays(1);
        createHousehold(manager, "H-QRD-" + suffix, personId, today.minusDays(2).toString());
        long campaign = createOpenCampaign(manager, "QRD-" + suffix, today, endsOn);
        long qrId = createContributionQr(resident, campaign);
        var qr = mvc.perform(get("/api/v1/payment-requests/{id}", qrId)
                        .header("Authorization", "Bearer " + resident))
                .andExpect(status().isOk()).andReturn();
        assertEquals(endsOn.atStartOfDay(TimeConstants.BUSINESS_ZONE).toInstant(),
                Instant.parse(mapper.readTree(qr.getResponse().getContentAsString()).path("expiresAt").asText()));
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", campaign)
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", qrId)
                        .header("Authorization", "Bearer " + resident))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    @Transactional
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
                        .content(mapper.writeValueAsString(Map.of("receivedAt", closedAt.toString(),
                                "bankReference", "FT-CLOSED-ON-TIME-" + suffix))))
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
                        .content(mapper.writeValueAsString(Map.of("receivedAt", closedAt.plusNanos(1_000).toString(),
                                "bankReference", "FT-CLOSED-LATE-" + suffix))))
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

    @Test
    @Transactional
    void rejectsReceiptBeforeQrCreationMinuteAndExposesVoidedPaymentStatus() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long personId = createPerson(manager, "QR time " + suffix);
        String resident = createAccountAndLogin("USER", personId, suffix + "R");

        long householdId = createHousehold(manager, "H-QRT-" + suffix, personId, today.minusDays(5).toString());
        long campaign = createOpenCampaign(manager, "QRT-" + suffix, today.minusDays(2), today.plusDays(5));
        MvcResult campRes = mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100000}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode campQr = mapper.readTree(campRes.getResponse().getContentAsString());
        long campReqId = campQr.path("id").asLong();
        String campRef = campQr.path("referenceCode").asText();
        Instant campCreatedAt = Instant.parse(campQr.path("createdAt").asText());

        // 6 hours before QR creation -> 422 INVALID_RECEIVED_AT
        mvc.perform(post("/api/v1/payment-requests/{id}/approve", campReqId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "bankReference", "FT-QR-MINUTE-" + suffix,
                                "receivedAt", campCreatedAt.minus(6, ChronoUnit.HOURS).toString()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_RECEIVED_AT"));

        // Same minute (00 seconds, matching HTML datetime-local) -> 200 APPROVED + POSTED
        MvcResult approvedRes = mvc.perform(post("/api/v1/payment-requests/{id}/approve", campReqId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "bankReference", "FT-QR-MINUTE-" + suffix,
                                "receivedAt", campCreatedAt.truncatedTo(ChronoUnit.MINUTES).toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedPaymentStatus").value("POSTED"))
                .andReturn();
        long paymentId = mapper.readTree(approvedRes.getResponse().getContentAsString())
                .path("approvedPaymentId").asLong();

        // VOID payment -> QR stays APPROVED with approvedPaymentStatus == VOIDED in detail & search
        mvc.perform(post("/api/v1/payments/{id}/void", paymentId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("reason", "Nhap nham"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOIDED"));

        mvc.perform(get("/api/v1/payment-requests/{id}", campReqId)
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedPaymentId").value(paymentId))
                .andExpect(jsonPath("$.approvedPaymentStatus").value("VOIDED"));

        mvc.perform(get("/api/v1/payment-requests")
                        .param("referenceCode", campRef)
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(campReqId))
                .andExpect(jsonPath("$.items[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.items[0].approvedPaymentStatus").value("VOIDED"));

        // Invoice QR also rejects receivedAt before creation minute
        long unitId = createActiveUnit(manager, "QRTU-" + suffix, "APARTMENT", "60.00");
        setupOwnershipAndResponsibility(manager, unitId, personId, today);
        long feeTypeId = createExternalFeeType(manager, "FTQRT-" + suffix);
        long[] inv = createIssuedInvoice(accountant, unitId, feeTypeId, today, 250000);
        MvcResult invQrRes = mvc.perform(get("/api/v1/payment-requests/by-invoice/{id}", inv[0])
                        .header("Authorization", "Bearer " + resident))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode invQr = mapper.readTree(invQrRes.getResponse().getContentAsString());
        long invReqId = invQr.path("id").asLong();
        Instant invCreatedAt = Instant.parse(invQr.path("createdAt").asText());

        mvc.perform(post("/api/v1/payment-requests/{id}/approve", invReqId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "bankReference", "FT-INVOICE-EARLY-" + suffix,
                                "receivedAt", invCreatedAt.minus(2, ChronoUnit.HOURS).toString()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_RECEIVED_AT"));
        assertTrue(householdId > 0);
    }

    @Test
    void twoAccountantsApprovingSameContributionQrConcurrentlyCreateOnlyOnePayment() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant1 = createAccountAndLogin("ACCOUNTANT", null, suffix + "A1");
        String accountant2 = createAccountAndLogin("ACCOUNTANT", null, suffix + "A2");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long personId = createPerson(manager, "QR race " + suffix);
        String resident = createAccountAndLogin("USER", personId, suffix + "R");

        long householdId = createHousehold(manager, "H-QRC-" + suffix, personId, today.minusDays(5).toString());
        long campaign = createOpenCampaign(manager, "QRC2-" + suffix, today.minusDays(2), today.plusDays(5));
        MvcResult qrRes = mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":75000}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode qrNode = mapper.readTree(qrRes.getResponse().getContentAsString());
        long reqId = qrNode.path("id").asLong();
        cleanupRequests.add(reqId);
        String idempotencyKey = "PR-" + qrNode.path("referenceCode").asText();

        mvc.perform(post("/api/v1/payment-requests/{id}/submit", reqId)
                        .header("Authorization", "Bearer " + resident))
                .andExpect(status().isOk());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<MvcResult> f1 = pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return mvc.perform(post("/api/v1/payment-requests/{id}/approve", reqId)
                                .header("Authorization", "Bearer " + accountant1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(Map.of("bankReference", "FT-A1-" + suffix))))
                        .andReturn();
            });
            Future<MvcResult> f2 = pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return mvc.perform(post("/api/v1/payment-requests/{id}/approve", reqId)
                                .header("Authorization", "Bearer " + accountant2)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(Map.of("bankReference", "FT-A2-" + suffix))))
                        .andReturn();
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            MvcResult r1 = f1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = f2.get(15, TimeUnit.SECONDS);
            assertEquals(200, r1.getResponse().getStatus(), r1.getResponse().getContentAsString());
            assertEquals(200, r2.getResponse().getStatus(), r2.getResponse().getContentAsString());

            JsonNode n1 = mapper.readTree(r1.getResponse().getContentAsString());
            JsonNode n2 = mapper.readTree(r2.getResponse().getContentAsString());
            assertEquals("APPROVED", n1.path("status").asText());
            assertEquals("APPROVED", n2.path("status").asText());
            long paymentId = n1.path("approvedPaymentId").asLong();
            assertEquals(paymentId, n2.path("approvedPaymentId").asLong());
            cleanupPayments.add(paymentId);

            Integer paymentCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM payment WHERE idempotency_key = ?", Integer.class, idempotencyKey);
            Integer receiptCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM receipt WHERE campaign_id = ? AND household_id = ?",
                    Integer.class, campaign, householdId);
            assertEquals(1, paymentCount);
            assertEquals(1, receiptCount);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void differentContributionQrsCannotPostTheSameBankReferenceUntilVoided() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        long person = createPerson(manager, "Duplicate QR reference " + suffix);
        String resident = createAccountAndLogin("USER", person, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long household = createHousehold(manager, "QR-DUP-" + suffix, person, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QR-DUP-" + suffix, today.minusDays(2), today.plusDays(2));
        long first = createContributionQr(resident, campaign);
        long second = createContributionQr(resident, campaign);
        String reference = "BANK-" + suffix;

        var approved = mvc.perform(post("/api/v1/payment-requests/{id}/approve", first)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("bankReference", reference))))
                .andExpect(status().isOk()).andReturn();
        long firstPayment = mapper.readTree(approved.getResponse().getContentAsString())
                .path("approvedPaymentId").asLong();
        cleanupPayments.add(firstPayment);

        String duplicate = mapper.writeValueAsString(Map.of("bankReference", "  " + reference.toLowerCase(Locale.ROOT) + "  "));
        mvc.perform(post("/api/v1/payment-requests/{id}/approve", second)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON).content(duplicate))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("BANK_REFERENCE_EXISTS"));
        mvc.perform(get("/api/v1/payment-requests/{id}", second).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM payment p JOIN receipt r ON r.payment_id = p.payment_id
                WHERE r.campaign_id = ? AND r.household_id = ? AND p.status = 'POSTED'
                """, Integer.class, campaign, household));

        mvc.perform(post("/api/v1/payments/{id}/void", firstPayment).header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Incorrect QR allocation\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOIDED"));
        var replacement = mvc.perform(post("/api/v1/payment-requests/{id}/approve", second)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON).content(duplicate))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andReturn();
        long replacementPayment = mapper.readTree(replacement.getResponse().getContentAsString())
                .path("approvedPaymentId").asLong();
        cleanupPayments.add(replacementPayment);
        assertNotEquals(firstPayment, replacementPayment);
    }

    @Test
    @Transactional
    void submittedRequestOutlivesTheQrDeadlineAndPendingRequestsUseEffectiveStatus() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        long person = createPerson(manager, "QR expiry " + suffix);
        String resident = createAccountAndLogin("USER", person, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        createHousehold(manager, "QR-EXP-" + suffix, person, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QR-EXP-" + suffix, today.minusDays(2), today.plusDays(2));
        long submitted = createContributionQr(resident, campaign);
        long expired = createContributionQr(resident, campaign);
        long pending = createContributionQr(resident, campaign);
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", submitted).header("Authorization", "Bearer " + resident))
                .andExpect(status().isOk());
        Instant received = Instant.now().minus(110, ChronoUnit.MINUTES);
        jdbc.update("""
                UPDATE payment_request
                SET created_at = UTC_TIMESTAMP(6) - INTERVAL 2 HOUR,
                    expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR,
                    submitted_at = CASE WHEN status = 'SUBMITTED'
                        THEN UTC_TIMESTAMP(6) - INTERVAL 110 MINUTE ELSE NULL END
                WHERE request_id IN (?, ?)
                """, submitted, expired);
        entityManager.clear();

        for (var expected : Map.of("SUBMITTED", submitted, "EXPIRED", expired, "PENDING", pending).entrySet()) {
            mvc.perform(get("/api/v1/payment-requests").header("Authorization", "Bearer " + accountant)
                            .param("campaignId", String.valueOf(campaign)).param("status", expected.getKey()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.items[0].id").value(expected.getValue()))
                    .andExpect(jsonPath("$.items[0].status").value(expected.getKey()));
        }
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", expired).header("Authorization", "Bearer " + resident))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("PAYMENT_REQUEST_EXPIRED"));
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", submitted).header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Reconciled statement note\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.residentNote").value("Reconciled statement note"));
        mvc.perform(post("/api/v1/payment-requests/{id}/approve", submitted).header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("receivedAt", received.toString(),
                                "bankReference", "FT-SUBMITTED-" + suffix))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @Transactional
    void approvalNeedsAStatementReferenceAndCanReuseTheResidentsReference() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        long person = createPerson(manager, "QR statement " + suffix);
        String resident = createAccountAndLogin("USER", person, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        createHousehold(manager, "QR-REF-" + suffix, person, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QR-REF-" + suffix, today.minusDays(2), today.plusDays(2));
        long requestId = createContributionQr(resident, campaign);
        String approve = "/api/v1/payment-requests/{id}/approve";

        mvc.perform(post(approve, requestId).header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bankReference\":\"   \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_BANK_REFERENCE"));
        mvc.perform(get("/api/v1/payment-requests/{id}", requestId).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.approvedPaymentId").isEmpty());

        String reference = "FT-STATEMENT-" + suffix;
        mvc.perform(post("/api/v1/payment-requests/{id}/submit", requestId)
                        .header("Authorization", "Bearer " + resident).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("bankReference", reference))))
                .andExpect(status().isOk());
        // ADR-001 #3: bỏ trống bankReference phải bị từ chối 422 kể cả khi cư dân đã gửi residentBankRef.
        mvc.perform(post(approve, requestId).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_BANK_REFERENCE"));
        // Kế toán xác nhận lại mã giao dịch đối soát từ sao kê -> 200 APPROVED.
        var approved = mvc.perform(post(approve, requestId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("bankReference", reference))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andReturn();
        long paymentId = mapper.readTree(approved.getResponse().getContentAsString()).path("approvedPaymentId").asLong();
        mvc.perform(get("/api/v1/payments/{id}", paymentId).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bankReference").value(reference));
    }

    @Test
    @Transactional
    void expiredRequestsNeedAnExplicitReceiptTimeAtOrBeforeTheDeadline() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        long person = createPerson(manager, "QR late reconciliation " + suffix);
        String resident = createAccountAndLogin("USER", person, suffix + "R");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        createHousehold(manager, "QR-LATE-" + suffix, person, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QR-LATE-" + suffix, today.minusDays(2), today.plusDays(2));
        long pending = createContributionQr(resident, campaign);
        long stored = createContributionQr(resident, campaign);
        jdbc.update("""
                UPDATE payment_request
                SET created_at = UTC_TIMESTAMP(6) - INTERVAL 2 HOUR,
                    expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR,
                    status = CASE WHEN request_id = ? THEN 'EXPIRED' ELSE status END
                WHERE request_id IN (?, ?)
                """, stored, pending, stored);
        entityManager.clear();
        String approve = "/api/v1/payment-requests/{id}/approve";
        String reference = "FT-EXPIRING-" + suffix;
        var detail = mvc.perform(get("/api/v1/payment-requests/{id}", pending)
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXPIRED")).andReturn();
        Instant expiresAt = Instant.parse(mapper.readTree(detail.getResponse().getContentAsString())
                .path("expiresAt").asText());
        for (var data : List.of(
                Map.of("bankReference", reference),
                Map.of("bankReference", reference, "receivedAt", expiresAt.plusSeconds(1).toString()))) {
            mvc.perform(post(approve, pending).header("Authorization", "Bearer " + accountant)
                            .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(data)))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("PAYMENT_REQUEST_EXPIRED"));
        }
        mvc.perform(get("/api/v1/payment-requests/{id}", pending).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.approvedPaymentId").isEmpty());
        var approved = mvc.perform(post(approve, pending).header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("bankReference", reference,
                                "receivedAt", expiresAt.toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andReturn();
        long paymentId = mapper.readTree(approved.getResponse().getContentAsString()).path("approvedPaymentId").asLong();
        mvc.perform(get("/api/v1/payments/{id}", paymentId).header("Authorization", "Bearer " + accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bankReference").value(reference))
                .andExpect(jsonPath("$.receipts[0].campaignId").value(campaign));
        mvc.perform(post(approve, stored).header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("bankReference", reference + "-STORED",
                                "receivedAt", expiresAt.minusSeconds(60).toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedPaymentId").isNumber());
    }

    @Test
    @Transactional
    void listsOnlyTheResidentsOwnQrsForTheRequestedCampaignEvenAfterClosing() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        long firstPerson = createPerson(manager, "First QR resident " + suffix);
        long secondPerson = createPerson(manager, "Second QR resident " + suffix);
        String first = createAccountAndLogin("USER", firstPerson, suffix + "R1");
        String second = createAccountAndLogin("USER", secondPerson, suffix + "R2");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        createHousehold(manager, "QR-MY1-" + suffix, firstPerson, today.minusDays(3).toString());
        createHousehold(manager, "QR-MY2-" + suffix, secondPerson, today.minusDays(3).toString());
        long campaign = createOpenCampaign(manager, "QR-MY-" + suffix, today.minusDays(2), today.plusDays(2));
        long elsewhere = createOpenCampaign(manager, "QR-ELSE-" + suffix, today.minusDays(2), today.plusDays(2));
        long mine = createContributionQr(first, campaign);
        long other = createContributionQr(second, campaign);
        createContributionQr(first, elsewhere);
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", campaign)
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/payment-requests/my").header("Authorization", "Bearer " + first)
                        .param("campaignId", String.valueOf(campaign)).param("status", "PENDING")
                        .param("payerPersonId", String.valueOf(secondPerson)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(mine));
        mvc.perform(get("/api/v1/payment-requests/{id}", mine).header("Authorization", "Bearer " + first))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/payment-requests/{id}", other).header("Authorization", "Bearer " + first))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/payment-requests/my").header("Authorization", "Bearer " + manager))
                .andExpect(status().isForbidden());
    }

    @Test
    void concurrentPaymentsAndVoidsNeverExceedTheInvoiceLineBalance() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long ownerId = createPerson(manager, "Pay race " + suffix);
        long unitId = createActiveUnit(manager, "RACE-" + suffix, "APARTMENT", "70.00");
        setupOwnershipAndResponsibility(manager, unitId, ownerId, today);
        long feeTypeId = createExternalFeeType(manager, "FTRACE-" + suffix);
        long lineId = createIssuedInvoice(accountant, unitId, feeTypeId, today, 100000)[1];

        // Bốn người cùng thu đủ 100k: chỉ một phiếu được ghi nhận.
        List<Integer> fullPayments = runConcurrently(4, i -> recordCash(accountant, lineId, 100000, suffix + "F" + i));
        assertEquals(1, fullPayments.stream().filter(status -> status == 201).count(), fullPayments.toString());
        assertEquals(3, fullPayments.stream().filter(status -> status == 409).count(), fullPayments.toString());
        assertLedgerMatchesLine(lineId, 100000);
        Long paidId = postedPaymentIds(lineId).getFirst();
        assertEquals(200, voidPayment(accountant, paidId));
        assertLedgerMatchesLine(lineId, 0);

        // Bốn phiếu 25k song song đều hợp lệ và phải cộng dồn đủ, không ghi đè nhau.
        List<Integer> partials = runConcurrently(4, i -> recordCash(accountant, lineId, 25000, suffix + "P" + i));
        assertEquals(List.of(201, 201, 201, 201), partials);
        assertLedgerMatchesLine(lineId, 100000);

        List<Long> posted = postedPaymentIds(lineId);
        assertEquals(List.of(200, 200, 200, 200), runConcurrently(4, i -> voidPayment(accountant, posted.get(i))));
        assertLedgerMatchesLine(lineId, 0);
    }

    @Test
    void cancelOrReplaceWaitingForAPaymentSeesTheCommittedPayment() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix + "A");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long ownerId = createPerson(manager, "Cancel race " + suffix);
        long feeTypeId = createExternalFeeType(manager, "FTCXL-" + suffix);
        Map<String, Object> replacement = Map.of(
                "dueDate", today.plusDays(15).toString(), "cancellationReason", "Sai so lieu",
                "issueImmediately", true,
                "lines", List.of(Map.of("feeTypeId", feeTypeId, "externalAmount", 90000)));

        for (var action : Map.<String, Map<String, ?>>of(
                "cancel", Map.of("reason", "Sai so lieu"), "replace", replacement).entrySet()) {
            long unitId = createActiveUnit(manager, action.getKey() + "-" + suffix, "APARTMENT", "70.00");
            setupOwnershipAndResponsibility(manager, unitId, ownerId, today);
            long[] invoice = createIssuedInvoice(accountant, unitId, feeTypeId, today, 100000);
            String body = mapper.writeValueAsString(action.getValue());

            ExecutorService pool = Executors.newSingleThreadExecutor();
            try {
                // Giữ khóa hóa đơn như một lượt thu tiền đang chạy; request hủy phải chờ rồi thấy số đã thu.
                Future<MvcResult> waiting = transactions.execute(status -> {
                    jdbc.queryForList("SELECT invoice_id FROM invoice WHERE invoice_id = ? FOR UPDATE", invoice[0]);
                    Future<MvcResult> request = pool.submit(() ->
                            mvc.perform(post("/api/v1/invoices/{id}/" + action.getKey(), invoice[0])
                                            .header("Authorization", "Bearer " + accountant)
                                            .contentType(MediaType.APPLICATION_JSON).content(body))
                                    .andReturn());
                    assertThrows(TimeoutException.class, () -> request.get(1500, TimeUnit.MILLISECONDS));
                    jdbc.update("UPDATE invoice_line SET paid_amount = 40000 WHERE invoice_line_id = ?", invoice[1]);
                    return request;
                });
                MvcResult result = waiting.get(10, TimeUnit.SECONDS);
                assertEquals(409, result.getResponse().getStatus(), action.getKey());
                assertEquals("INVOICE_HAS_PAYMENTS", mapper.readTree(result.getResponse().getContentAsString())
                        .path("errorCode").asText());
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void residentCannotFloodACampaignWithOpenPaymentRequests() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String manager = createAccountAndLogin("MANAGER", null, suffix + "M");
        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        long personId = createPerson(manager, "QR flood " + suffix);
        String resident = createAccountAndLogin("USER", personId, suffix + "R");
        createHousehold(manager, "H-QRF-" + suffix, personId, today.minusDays(5).toString());
        long campaign = createOpenCampaign(manager, "QRF-" + suffix, today.minusDays(2), today.plusDays(5));

        for (int i = 0; i < 10; i++) {
            createContributionQr(resident, campaign);
        }

        mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":50000}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_REQUEST_LIMIT"));
    }

    @Test
    void extremePageAndDateFiltersAreRejectedInsteadOfFailing() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String accountant = createAccountAndLogin("ACCOUNTANT", null, suffix);

        mvc.perform(get("/api/v1/payments").param("page", "2147483647").param("size", "100")
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE"));
        mvc.perform(get("/api/v1/payments").param("receivedFrom", "+1000000000-01-01T00:00:00Z")
                        .header("Authorization", "Bearer " + accountant))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_DATE_RANGE"));
    }

    private interface IndexedCall {
        int run(int index) throws Exception;
    }

    private static List<Integer> runConcurrently(int count, IndexedCall call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return call.run(index);
                }));
            }
            start.countDown();
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private int recordCash(String accountant, long lineId, long amount, String key) throws Exception {
        return mvc.perform(post("/api/v1/payments")
                        .header("Authorization", "Bearer " + accountant)
                        .header("Idempotency-Key", "RACE-" + key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "payerName", "Nguoi nop",
                                "totalAmount", amount,
                                "paymentMethod", "CASH",
                                "receipts", List.of(Map.of(
                                        "purposeType", "FEE", "invoiceLineId", lineId, "amount", amount))))))
                .andReturn().getResponse().getStatus();
    }

    private int voidPayment(String accountant, long paymentId) throws Exception {
        return mvc.perform(post("/api/v1/payments/{id}/void", paymentId)
                        .header("Authorization", "Bearer " + accountant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Nhap nham\"}"))
                .andReturn().getResponse().getStatus();
    }

    private List<Long> postedPaymentIds(long lineId) {
        return jdbc.queryForList("SELECT p.payment_id FROM payment p JOIN receipt r ON r.payment_id = p.payment_id "
                + "WHERE r.invoice_line_id = ? AND p.status = 'POSTED'", Long.class, lineId);
    }

    private void assertLedgerMatchesLine(long lineId, long expected) {
        assertEquals(expected, jdbc.queryForObject("SELECT COALESCE(SUM(r.amount), 0) FROM payment p "
                + "JOIN receipt r ON r.payment_id = p.payment_id "
                + "WHERE r.invoice_line_id = ? AND p.status = 'POSTED'", Long.class, lineId));
        assertEquals(expected, jdbc.queryForObject(
                "SELECT paid_amount FROM invoice_line WHERE invoice_line_id = ?", Long.class, lineId));
    }

    private long createContributionQr(String resident, long campaign) throws Exception {
        var result = mvc.perform(post("/api/v1/payment-requests/by-campaign/{id}", campaign)
                        .header("Authorization", "Bearer " + resident)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":50000}"))
                .andExpect(status().isCreated()).andReturn();
        long requestId = mapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
        cleanupRequests.add(requestId);
        return requestId;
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
        long id = mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
        cleanupPersons.add(id);
        return id;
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
        cleanupUnits.add(id);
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
        long id = mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
        cleanupFeeTypes.add(id);
        return id;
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
        cleanupInvoices.add(invoiceId);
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
        long id = mapper.readTree(res.getResponse().getContentAsString()).path("householdId").asLong();
        cleanupHouseholds.add(id);
        return id;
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
        cleanupCampaigns.add(id);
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
            cleanupPersons.add(resolvedPersonId);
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
        cleanupAccounts.add(accountId);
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

package com.project.bluemoon.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.billing.api.BillingObligationGateway;
import com.project.bluemoon.billing.api.FeeAllocationCommand;
import com.project.bluemoon.billing.api.FeeReceiptAllocation;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;

@SpringBootTest
@AutoConfigureMockMvc
class BillingMySqlIntegrationTest {
    private static final String SQL_INSERT_PERSON = loadSql("billing/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("billing/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("billing/insert_user_role.sql");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired BillingObligationGateway billingObligationGateway;

    @Test
    @Transactional
    void generateMonthlyBatchUsesDayOneSnapshotAfterMidMonthTransferAndSkipsMissingKioskRate()
            throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long ownerA = createPerson(managerToken, "Owner A " + suffix);
        long ownerB = createPerson(managerToken, "Owner B " + suffix);

        // 1. Căn APARTMENT: 75.55 m², sở hữu bởi A từ 01/01/2026 và chuyển nhượng cho B ngày 15/06/2026 (giữa tháng)
        long aptId = createActiveUnit(managerToken, "BA-" + suffix, "APARTMENT", "75.55");
        long ownAId = recordOwnership(managerToken, aptId, ownerA, "2026-01-01");
        assignBillingResponsibility(managerToken, aptId, ownerA, "OWNER", ownAId, "2026-01-01", "HD-A");
        transferOwnership(managerToken, aptId, "2026-06-15", ownerB, "HD-B");

        // 2. Căn KIOSK: 30.00 m², có người chịu phí nhưng KHÔNG cấu hình đơn giá cho KIOSK (L-09)
        long kioskId = createActiveUnit(managerToken, "BK-" + suffix, "KIOSK", "30.00");
        assignBillingResponsibility(
                managerToken, kioskId, ownerA, "BUILDING_TENANT", null, "2026-01-01", "HD-KIOSK");

        // 3. Cấu hình loại phí bắt buộc AREA_RATE + đơn giá chỉ cho APARTMENT (6505 đ/m² -> 75.55 * 6505 = 491452.75 -> 491453)
        long feeTypeId = createFeeType(managerToken, "MGMT_" + suffix, "AREA_RATE", "m2", true);
        createFeeRate(managerToken, feeTypeId, "APARTMENT", "6505.0000", "2026-01-01");

        // 4. Kế toán lập hóa đơn hàng loạt kỳ 2026-06
        MvcResult batchRes = mvc.perform(post("/api/v1/invoices/generate-monthly")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "billingMonth": "2026-06",
                                  "dueDate": "2026-06-25",
                                  "issueImmediately": true
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(batchRes.getResponse().getContentAsString());
        JsonNode createdAptInvoice = null;
        for (JsonNode item : body.path("createdInvoices")) {
            if (item.path("unitId").asLong() == aptId) {
                createdAptInvoice = item;
                break;
            }
        }
        assertNotNull(createdAptInvoice, "APARTMENT must receive an invoice");
        // Ngày 01/06 chủ sở hữu vẫn là ownerA (L-04) và thành tiền làm tròn HALF_UP = 491453 (L-09)
        assertEquals(ownerA, createdAptInvoice.path("billedPersonId").asLong());
        assertEquals("Owner A " + suffix, createdAptInvoice.path("billedPersonNameSnapshot").asText());
        assertEquals(new BigDecimal("491453"), createdAptInvoice.path("totalAmount").decimalValue());
        assertEquals("ISSUED", createdAptInvoice.path("status").asText());

        boolean kioskSkippedForMissingRate = false;
        for (JsonNode skipped : body.path("skippedUnits")) {
            if (skipped.path("unitId").asLong() == kioskId
                    && "SKIPPED_MISSING_FEE_RATE".equals(skipped.path("reasonCode").asText())) {
                kioskSkippedForMissingRate = true;
                break;
            }
        }
        assertTrue(kioskSkippedForMissingRate, "KIOSK without fee_rate must be skipped, not fallback to APARTMENT");
    }

    @Test
    @Transactional
    void invoiceLifecycleUpdateIssueAndReplaceReleasesActiveMonthConstraint() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long ownerId = createPerson(managerToken, "Owner Life " + suffix);
        long unitId = createActiveUnit(managerToken, "BL-" + suffix, "APARTMENT", "50.00");
        long ownId = recordOwnership(managerToken, unitId, ownerId, "2026-01-01");
        assignBillingResponsibility(managerToken, unitId, ownerId, "OWNER", ownId, "2026-01-01", "HD-L");

        long fixedFeeTypeId = createFeeType(managerToken, "CLEAN_" + suffix, "FIXED", "căn", false);
        createFeeRate(managerToken, fixedFeeTypeId, "APARTMENT", "120000.0000", "2026-01-01");

        MvcResult draftRes = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "billingMonth", "2026-05",
                                "dueDate", "2026-05-20",
                                "lines", List.of(Map.of("feeTypeId", fixedFeeTypeId))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.billedPersonNameSnapshot").value("Owner Life " + suffix))
                .andReturn();
        long draftId = mapper.readTree(draftRes.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(put("/api/v1/invoices/{id}", draftId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "dueDate", "2026-05-25",
                                "lines", List.of(Map.of("feeTypeId", fixedFeeTypeId, "description", "Phí vệ sinh T5")),
                                "version", 0L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(post("/api/v1/invoices/{id}/issue", draftId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"));

        // Thay thế hóa đơn ISSUED chưa thu đồng nào -> nhả active_unit_id và tạo revisionNumber = 2
        mvc.perform(post("/api/v1/invoices/{id}/replace", draftId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "cancellationReason", "Cập nhật hạn nộp",
                                "dueDate", "2026-05-30",
                                "lines", List.of(Map.of("feeTypeId", fixedFeeTypeId)),
                                "issueImmediately", true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revisionNumber").value(2))
                .andExpect(jsonPath("$.replacesInvoiceId").value(draftId))
                .andExpect(jsonPath("$.status").value("ISSUED"));
    }

    @Test
    @Transactional
    void billingObligationGatewayAllocatesBlocksCancelAndReverses() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long ownerId = createPerson(managerToken, "Owner Pay " + suffix);
        long unitId = createActiveUnit(managerToken, "BP-" + suffix, "APARTMENT", "60.00");
        long ownId = recordOwnership(managerToken, unitId, ownerId, "2026-01-01");
        assignBillingResponsibility(managerToken, unitId, ownerId, "OWNER", ownId, "2026-01-01", "HD-P");

        long extFeeTypeId = createFeeType(managerToken, "EXT_" + suffix, "EXTERNAL_AMOUNT", "đợt", false);
        MvcResult createdRes = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "billingMonth", "2026-04",
                                "dueDate", "2026-04-20",
                                "lines", List.of(Map.of("feeTypeId", extFeeTypeId, "externalAmount", 300000))))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode created = mapper.readTree(createdRes.getResponse().getContentAsString());
        long invoiceId = created.path("id").asLong();
        long lineId = created.path("lines").get(0).path("id").asLong();

        mvc.perform(post("/api/v1/invoices/{id}/issue", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());

        List<FeeReceiptAllocation> allocations = billingObligationGateway.allocateFeeReceipts(
                List.of(new FeeAllocationCommand(lineId, new BigDecimal("100000"))));
        assertEquals(new BigDecimal("200000"), allocations.getFirst().remainingAfterAllocation());

        // Đã có paid_amount > 0 -> L-08 cấm hủy hóa đơn
        mvc.perform(post("/api/v1/invoices/{id}/cancel", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Thử hủy khi đã thu\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(BillingErrors.INVOICE_HAS_PAYMENTS));

        // Sau khi VOID hoàn đảo paid_amount về 0 -> được phép hủy
        billingObligationGateway.reverseFeeReceipts(
                List.of(new FeeAllocationCommand(lineId, new BigDecimal("100000"))));
        mvc.perform(post("/api/v1/invoices/{id}/cancel", invoiceId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Hủy sau khi VOID\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void billingObligationGatewayRejectsCallsOutsideTransaction() {
        assertThrows(
                IllegalTransactionStateException.class,
                () -> billingObligationGateway.allocateFeeReceipts(
                        List.of(new FeeAllocationCommand(1L, new BigDecimal("10000")))));
    }

    @Test
    @Transactional
    void residentUserOnlySeesOwnIssuedInvoicesAndCannotViewDraftOrOthers() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createActiveUserAndLogin("MANAGER", suffix);
        String accountantToken = createActiveUserAndLogin("ACCOUNTANT", suffix);

        long residentA = createPerson(managerToken, "Cu Dan A " + suffix);
        long residentB = createPerson(managerToken, "Cu Dan B " + suffix);
        String userAToken = createActiveAccountForPersonAndLogin(residentA, "USER", "a_" + suffix);

        long unitA = createActiveUnit(managerToken, "UA-" + suffix, "APARTMENT", "60.00");
        long ownA = recordOwnership(managerToken, unitA, residentA, "2026-01-01");
        assignBillingResponsibility(managerToken, unitA, residentA, "OWNER", ownA, "2026-01-01", "HD-UA");

        long unitB = createActiveUnit(managerToken, "UB-" + suffix, "APARTMENT", "70.00");
        long ownB = recordOwnership(managerToken, unitB, residentB, "2026-01-01");
        assignBillingResponsibility(managerToken, unitB, residentB, "OWNER", ownB, "2026-01-01", "HD-UB");

        long extFeeTypeId = createFeeType(managerToken, "EXTU_" + suffix, "EXTERNAL_AMOUNT", "đợt", false);

        long invAIssuedId = createDraftAndOptionallyIssue(
                accountantToken, unitA, "2026-05", extFeeTypeId, 200000, true);
        long invADraftId = createDraftAndOptionallyIssue(
                accountantToken, unitA, "2026-06", extFeeTypeId, 250000, false);
        long invBIssuedId = createDraftAndOptionallyIssue(
                accountantToken, unitB, "2026-05", extFeeTypeId, 300000, true);

        mvc.perform(get("/api/v1/invoices/{id}", invAIssuedId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.billedPersonId").value(residentA))
                .andExpect(jsonPath("$.billedPersonNameSnapshot").value("Cu Dan A " + suffix));

        mvc.perform(get("/api/v1/invoices/{id}", invADraftId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/invoices/{id}", invBIssuedId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isForbidden());

        MvcResult listRes = mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + userAToken)
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andReturn();
        Set<Long> visibleIds = new HashSet<>();
        for (JsonNode item : mapper.readTree(listRes.getResponse().getContentAsString()).path("items")) {
            visibleIds.add(item.path("id").asLong());
        }
        assertTrue(visibleIds.contains(invAIssuedId));
        assertFalse(visibleIds.contains(invADraftId));
        assertFalse(visibleIds.contains(invBIssuedId));

        mvc.perform(get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + userAToken)
                        .param("billedPersonId", String.valueOf(residentB)))
                .andExpect(status().isForbidden());

        // Cư dân USER A tự xuất Excel hóa đơn ISSUED của mình -> 200 OK; DRAFT và của B -> 403
        MvcResult excelRes = mvc.perform(get("/api/v1/invoices/{id}/export/excel", invAIssuedId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isOk())
                .andReturn();
        try (XSSFWorkbook wb = new XSSFWorkbook(
                new ByteArrayInputStream(excelRes.getResponse().getContentAsByteArray()))) {
            StringBuilder text = new StringBuilder();
            for (Row r : wb.getSheetAt(0)) {
                for (Cell c : r) {
                    if (c.getCellType() == CellType.STRING) {
                        text.append(c.getStringCellValue()).append('\n');
                    }
                }
            }
            assertTrue(text.toString().contains("Cu Dan A " + suffix));
            assertTrue(text.toString().contains("TRƯỞNG BAN QUẢN LÝ"));
        }
        mvc.perform(get("/api/v1/invoices/{id}/export/excel", invADraftId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invoices/{id}/export/excel", invBIssuedId)
                        .header("Authorization", "Bearer " + userAToken))
                .andExpect(status().isForbidden());
    }

    private long createDraftAndOptionallyIssue(
            String accountantToken,
            long unitId,
            String billingMonth,
            long feeTypeId,
            int externalAmount,
            boolean issue)
            throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "billingMonth", billingMonth,
                                "dueDate", billingMonth + "-25",
                                "lines", List.of(Map.of("feeTypeId", feeTypeId, "externalAmount", externalAmount))))))
                .andExpect(status().isCreated())
                .andReturn();
        long invoiceId = mapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        if (issue) {
            mvc.perform(post("/api/v1/invoices/{id}/issue", invoiceId)
                            .header("Authorization", "Bearer " + accountantToken))
                    .andExpect(status().isOk());
        }
        return invoiceId;
    }

    private String createActiveAccountForPersonAndLogin(long personId, String roleCode, String suffix)
            throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String username = "bm_" + roleCode.toLowerCase() + "_" + suffix.toLowerCase() + "_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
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

    private String createActiveUserAndLogin(String roleCode, String suffix) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String username = "bm_" + roleCode.toLowerCase() + "_" + suffix + "_" + shortId;
        String password = UUID.randomUUID().toString();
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

    private long createActiveUnit(String managerToken, String code, String unitType, String area)
            throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitCode", code,
                                "floorNumber", 1,
                                "unitType", unitType,
                                "billableAreaM2", new BigDecimal(area)))))
                .andReturn();
        assertEquals(201, created.getResponse().getStatus());
        long unitId = mapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        MvcResult activated = mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                        .header("Authorization", "Bearer " + managerToken))
                .andReturn();
        assertEquals(200, activated.getResponse().getStatus());
        return unitId;
    }

    private long recordOwnership(String managerToken, long unitId, long personId, String validFrom)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/units/{id}/ownerships", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "ownerPersonId", personId,
                                "sharePercentage", new BigDecimal("100.00"),
                                "validFrom", validFrom))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private void assignBillingResponsibility(
            String managerToken,
            long unitId,
            long personId,
            String type,
            Long ownershipId,
            String validFrom,
            String evidenceRef)
            throws Exception {
        Map<String, Object> body = ownershipId != null
                ? Map.of(
                        "responsiblePersonId", personId,
                        "responsibilityType", type,
                        "ownershipId", ownershipId,
                        "validFrom", validFrom,
                        "evidenceRef", evidenceRef)
                : Map.of(
                        "responsiblePersonId", personId,
                        "responsibilityType", type,
                        "validFrom", validFrom,
                        "evidenceRef", evidenceRef);
        MvcResult res = mvc.perform(post("/api/v1/units/{id}/billing-responsibilities", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
    }

    private void transferOwnership(
            String managerToken, long unitId, String transferDate, long newOwnerId, String evidenceRef)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/units/{id}/ownerships/transfer", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "transferDate", transferDate,
                                "newOwners", List.of(Map.of(
                                        "ownerPersonId", newOwnerId,
                                        "sharePercentage", new BigDecimal("100.00"))),
                                "billingResponsiblePersonId", newOwnerId,
                                "billingEvidenceRef", evidenceRef))))
                .andReturn();
        assertEquals(200, res.getResponse().getStatus());
    }

    private long createFeeType(
            String managerToken, String feeCode, String method, String uom, boolean mandatory)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/fee-types")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "feeCode", feeCode,
                                "feeName", "Fee " + feeCode,
                                "calculationMethod", method,
                                "unitOfMeasure", uom,
                                "mandatory", mandatory,
                                "active", true))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private void createFeeRate(
            String managerToken, long feeTypeId, String unitType, String unitPrice, String validFrom)
            throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/fee-types/{id}/rates", feeTypeId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitType", unitType,
                                "unitPrice", new BigDecimal(unitPrice),
                                "validFrom", validFrom))))
                .andReturn();
        assertEquals(201, res.getResponse().getStatus());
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

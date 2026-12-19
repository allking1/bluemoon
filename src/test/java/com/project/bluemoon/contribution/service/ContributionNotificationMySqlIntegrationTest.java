package com.project.bluemoon.contribution.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.contribution.support.ContributionTestFixtures;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Kiểm thử tích hợp end-to-end KHÔNG gắn {@code @Transactional} để transaction mở đợt commit thật,
 * xác minh listener {@code AFTER_COMMIT} gửi thông báo {@code CONTRIBUTION} tới tài khoản {@code ACTIVE}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ContributionNotificationMySqlIntegrationTest {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private ContributionCampaignRepository campaigns;

    private ContributionTestFixtures fixtures;
    private ContributionTestFixtures.AccountHandle manager;
    private ContributionTestFixtures.AccountHandle accountant;
    private ContributionTestFixtures.AccountHandle resident;
    private long pendingAccountId;
    private String codePrefix;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ContributionTestFixtures(
                mvc, objectMapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock, campaigns);
        codePrefix = "CNTF-" + fixtures.suffix().substring(0, 6);
        manager = fixtures.createActiveAccount("MANAGER", "cntf_mgr");
        accountant = fixtures.createActiveAccount("ACCOUNTANT", "cntf_acc");
        resident = fixtures.createActiveAccount("USER", "cntf_usr");
        pendingAccountId = fixtures.createPendingUserAccount("cntf_pend");
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void openingBoundedAndUnboundedCampaignsDeliverNotificationsOnlyToActiveAccounts() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate startsOn = today.plusDays(1);
        LocalDate endsOn = today.plusDays(15);

        // 1. Tạo đợt DRAFT -> chưa phát thông báo
        long boundedId = fixtures.createCampaign(
                manager.token(),
                codePrefix + "-BND",
                "Quỹ Trung Thu " + codePrefix,
                "Vận động tự nguyện tổ chức Trung Thu",
                startsOn,
                endsOn);
        assertEquals(0, fixtures.countNotificationMessagesForCampaign(boundedId));
        assertTrue(findContributionNotifications(resident.token(), boundedId).isEmpty());

        // 2. Mở đợt DRAFT -> OPEN: cư dân & kế toán ACTIVE đều nhận thông báo; pending KHÔNG nhận
        fixtures.openCampaign(manager.token(), boundedId);

        assertEquals(1, fixtures.countNotificationMessagesForCampaign(boundedId));
        assertEquals(1, fixtures.countNotificationRecipientsForCampaign(resident.accountId(), boundedId));
        assertEquals(1, fixtures.countNotificationRecipientsForCampaign(accountant.accountId(), boundedId));
        assertEquals(0, fixtures.countNotificationRecipientsForCampaign(pendingAccountId, boundedId));

        List<JsonNode> boundedItems = findContributionNotifications(resident.token(), boundedId);
        assertEquals(1, boundedItems.size());
        JsonNode boundedNotification = boundedItems.getFirst();
        assertEquals("SYSTEM", boundedNotification.path("sourceType").asText());
        assertEquals("CONTRIBUTION", boundedNotification.path("category").asText());
        assertEquals("NORMAL", boundedNotification.path("priority").asText());
        assertEquals("CONTRIBUTION_CAMPAIGN", boundedNotification.path("referenceType").asText());
        assertEquals(boundedId, boundedNotification.path("referenceId").asLong());
        assertFalse(boundedNotification.path("read").asBoolean());
        assertTrue(boundedNotification.path("title").asText().contains("Quỹ Trung Thu " + codePrefix));

        String content = boundedNotification.path("content").asText();
        assertNotNull(content);
        assertTrue(content.contains(codePrefix + "-BND"));
        assertTrue(content.contains(startsOn.format(DATE_FMT)));
        assertTrue(content.contains(endsOn.minusDays(1).format(DATE_FMT)));
        assertFalse(content.contains(endsOn.format(DATE_FMT)));
        assertTrue(content.contains("Vận động tự nguyện tổ chức Trung Thu."));
        assertTrue(content.contains("tự nguyện"));

        // 3. Mở lại đợt đã OPEN (409) và đóng đợt (OPEN -> CLOSED) không tạo thêm thông báo mới
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", boundedId)
                        .header("Authorization", "Bearer " + manager.token()))
                .andExpect(status().isConflict());
        fixtures.closeCampaign(manager.token(), boundedId);
        assertEquals(1, fixtures.countNotificationMessagesForCampaign(boundedId));
        assertEquals(1, fixtures.countNotificationRecipientsForCampaign(resident.accountId(), boundedId));

        // 4. Mở đợt không có ngày kết thúc (endsOn = null)
        long unboundedId = fixtures.createCampaign(
                manager.token(),
                codePrefix + "-UNB",
                "Quỹ Khuyến học " + codePrefix,
                null,
                today,
                null);
        fixtures.openCampaign(manager.token(), unboundedId);
        assertEquals(1, fixtures.countNotificationMessagesForCampaign(unboundedId));

        List<JsonNode> unboundedItems = findContributionNotifications(resident.token(), unboundedId);
        assertEquals(1, unboundedItems.size());
        String unboundedContent = unboundedItems.getFirst().path("content").asText();
        assertTrue(unboundedContent.contains(today.format(DATE_FMT)));
        assertTrue(unboundedContent.contains("chưa ấn định ngày kết thúc"));
        assertFalse(unboundedContent.contains("Nội dung:"));
    }

    @Test
    void failedOpenForExpiredCampaignDoesNotDeliverNotification() throws Exception {
        LocalDate today = fixtures.today();
        long expiredId = fixtures.createCampaign(
                manager.token(),
                codePrefix + "-EXP",
                "Đợt đã hết hạn",
                null,
                today.minusDays(10),
                today);

        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", expiredId)
                        .header("Authorization", "Bearer " + manager.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(ContributionErrors.CAMPAIGN_ALREADY_ENDED));

        assertEquals(0, fixtures.countNotificationMessagesForCampaign(expiredId));
        assertEquals(0, fixtures.countNotificationRecipientsForCampaign(resident.accountId(), expiredId));
    }

    private List<JsonNode> findContributionNotifications(String token, long campaignId) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/notifications/my")
                        .param("category", "CONTRIBUTION")
                        .param("size", "50")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString()).path("items");
        List<JsonNode> matches = new ArrayList<>();
        for (JsonNode item : items) {
            if ("CONTRIBUTION_CAMPAIGN".equals(item.path("referenceType").asText())
                    && item.path("referenceId").asLong() == campaignId) {
                matches.add(item);
            }
        }
        return matches;
    }
}

package com.project.bluemoon.contribution.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.contribution.dto.request.CreateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.request.UpdateContributionCampaignRequest;
import com.project.bluemoon.contribution.entity.ContributionCampaign;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.contribution.support.ContributionTestFixtures;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class ContributionCampaignControllerIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private ContributionCampaignRepository campaigns;

    private ContributionTestFixtures fixtures;
    private long managerAccountId;
    private String adminToken;
    private String managerToken;
    private String accountantToken;
    private String userToken;
    private String codePrefix;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ContributionTestFixtures(
                mvc, objectMapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock, campaigns);
        codePrefix = "CON-" + fixtures.suffix().substring(0, 8);
        adminToken = fixtures.createActiveAccount("ADMIN", "admin").token();
        var manager = fixtures.createActiveAccount("MANAGER", "manager");
        managerAccountId = manager.accountId();
        managerToken = manager.token();
        accountantToken = fixtures.createActiveAccount("ACCOUNTANT", "accountant").token();
        userToken = fixtures.createActiveAccount("USER", "user").token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void createsDraftUpdatesVersionedDraftAndTransitionsLifecycle() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate startsOn = today.plusDays(1);
        LocalDate endsOn = today.plusDays(10);

        MvcResult created = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateContributionCampaignRequest(
                                "  " + codePrefix + "-TET  ",
                                "  Quỹ Tết 2027  ",
                                "   ",
                                startsOn,
                                endsOn))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/contribution-campaigns/")))
                .andExpect(jsonPath("$.campaignCode", is(codePrefix + "-TET")))
                .andExpect(jsonPath("$.campaignName", is("Quỹ Tết 2027")))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.startsOn", is(startsOn.toString())))
                .andExpect(jsonPath("$.endsOn", is(endsOn.toString())))
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.createdByAccountId", is((int) managerAccountId)))
                .andExpect(jsonPath("$.createdAt", notNullValue()))
                .andExpect(jsonPath("$.openedByAccountId").doesNotExist())
                .andExpect(jsonPath("$.openedAt").doesNotExist())
                .andExpect(jsonPath("$.closedByAccountId").doesNotExist())
                .andExpect(jsonPath("$.closedAt").doesNotExist())
                .andExpect(jsonPath("$.version", is(0)))
                .andReturn();

        long id = campaignIdOf(created);
        assertEquals("/api/v1/contribution-campaigns/" + id, created.getResponse().getHeader("Location"));

        // Update draft v0 -> v1
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                "  " + codePrefix + "-TET-UPD  ",
                                "  Quỹ Tết (Cập nhật) ",
                                "  Mô tả mới  ",
                                today.minusDays(1),
                                today.plusDays(20),
                                0L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignCode", is(codePrefix + "-TET-UPD")))
                .andExpect(jsonPath("$.campaignName", is("Quỹ Tết (Cập nhật)")))
                .andExpect(jsonPath("$.description", is("Mô tả mới")))
                .andExpect(jsonPath("$.startsOn", is(today.minusDays(1).toString())))
                .andExpect(jsonPath("$.endsOn", is(today.plusDays(20).toString())))
                .andExpect(jsonPath("$.version", is(1)));

        // Update draft v1 -> v2 clearing description and endsOn
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-TET-UPD",
                                "Quỹ Tết (Mở hạn)",
                                "  ",
                                today.minusDays(1),
                                null,
                                1L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.endsOn").doesNotExist())
                .andExpect(jsonPath("$.version", is(2)));

        // Stale version rejected with 409 CAMPAIGN_VERSION_CONFLICT
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-TET-UPD",
                                "Stale",
                                null,
                                today.minusDays(1),
                                null,
                                1L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CONCURRENCY_CONFLICT")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_VERSION_CONFLICT")));

        // Cannot close DRAFT directly
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_OPEN")));

        // Open campaign -> v3
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OPEN")))
                .andExpect(jsonPath("$.openedByAccountId", is((int) managerAccountId)))
                .andExpect(jsonPath("$.openedAt", notNullValue()))
                .andExpect(jsonPath("$.closedByAccountId").doesNotExist())
                .andExpect(jsonPath("$.closedAt").doesNotExist())
                .andExpect(jsonPath("$.version", is(3)));

        // Detail endpoint accessible to MANAGER and ACCOUNTANT
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId", is((int) id)))
                .andExpect(jsonPath("$.status", is("OPEN")));

        // Cannot update or reopen OPEN campaign
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-TET-UPD", "Nope", null, today, null, 3L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_DRAFT")));

        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_DRAFT")));

        // Close campaign -> v4
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CLOSED")))
                .andExpect(jsonPath("$.closedByAccountId", is((int) managerAccountId)))
                .andExpect(jsonPath("$.closedAt", notNullValue()))
                .andExpect(jsonPath("$.version", is(4)));

        // Cannot update, reopen, or close again after CLOSED
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-TET-UPD", "Nope", null, today, null, 4L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_DRAFT")));

        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_DRAFT")));

        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_STATUS_NOT_OPEN")));

        // Also allow opening before startsOn and closing before startsOn
        long futureId = fixtures.createCampaign(
                managerToken, codePrefix + "-FUT", "Future Campaign", null,
                today.plusDays(5), today.plusDays(15));
        fixtures.openCampaign(managerToken, futureId);
        fixtures.closeCampaign(managerToken, futureId);

        ContributionCampaign persistedFuture = campaigns.findById(futureId).orElseThrow();
        assertEquals(ContributionCampaignStatus.CLOSED, persistedFuture.getStatus());
        assertNotNull(persistedFuture.getOpenedAt());
        assertNotNull(persistedFuture.getClosedAt());
        assertNull(campaigns.findById(id).orElseThrow().getDescription());
    }

    @Test
    void rejectsOpeningCampaignThatEndedOnOrBeforeBusinessToday() throws Exception {
        LocalDate today = fixtures.today();

        long endedTodayId = fixtures.createCampaign(
                managerToken, codePrefix + "-END0", "Ended Today", null,
                today.minusDays(5), today);
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", endedTodayId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_ALREADY_ENDED")));

        long endedPastId = fixtures.createCampaign(
                managerToken, codePrefix + "-END1", "Ended Yesterday", null,
                today.minusDays(10), today.minusDays(1));
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", endedPastId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INVALID_STATE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_ALREADY_ENDED")));

        long endsTomorrowId = fixtures.createCampaign(
                managerToken, codePrefix + "-END2", "Ends Tomorrow", null,
                today.minusDays(5), today.plusDays(1));
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", endsTomorrowId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OPEN")));

        long lateOpenUnboundedId = fixtures.createCampaign(
                managerToken, codePrefix + "-LATE-OPEN", "Late Open No End", null,
                today.minusDays(5), null);
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", lateOpenUnboundedId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("OPEN")))
                .andExpect(jsonPath("$.openedByAccountId", is((int) managerAccountId)))
                .andExpect(jsonPath("$.openedAt", notNullValue()));

        assertEquals(ContributionCampaignStatus.DRAFT, campaigns.findById(endedTodayId).orElseThrow().getStatus());
        assertEquals(ContributionCampaignStatus.DRAFT, campaigns.findById(endedPastId).orElseThrow().getStatus());
        assertEquals(ContributionCampaignStatus.OPEN, campaigns.findById(lateOpenUnboundedId).orElseThrow().getStatus());
    }

    @Test
    void searchesAndFiltersCampaignsWithLikeEscapingDateBoundariesAndPaging() throws Exception {
        LocalDate today = fixtures.today();

        long c1 = fixtures.createCampaign(
                managerToken, codePrefix + "_1%A", "Quỹ_Cứu_Trợ%1", "Open bounded",
                today.minusDays(10), today.plusDays(10));
        fixtures.openCampaign(managerToken, c1);

        long c2 = fixtures.createCampaign(
                managerToken, codePrefix + "-11A", "Quỹ Trợ 11", "Draft bounded",
                today, today.plusDays(5));

        long c3 = fixtures.createCampaign(
                managerToken, codePrefix + "\\SLASH", "Quỹ\\Đặc Biệt", "Closed unbounded",
                today.minusDays(20), null);
        fixtures.openCampaign(managerToken, c3);
        fixtures.closeCampaign(managerToken, c3);

        long c4 = fixtures.createCampaign(
                managerToken, codePrefix + "XSLASH", "Quỹ Thường", "Open future start",
                today.plusDays(5), today.plusDays(15));
        fixtures.openCampaign(managerToken, c4);

        // Escape '_' and '%' in campaignCode
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", "_1%")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)));

        // Escape '\' case-insensitively in campaignCode
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix + "\\slash")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c3)));

        // Filter by campaignName with trimmed/escaped special chars
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("campaignName", "  trợ%1 ")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)));

        // Filter by status
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("status", "OPEN")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c4)));

        // effectiveOn boundary checks: [startsOn, endsOn)
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("effectiveOn", today.minusDays(11).toString())
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c3)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("effectiveOn", today.minusDays(10).toString())
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c3)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("effectiveOn", today.plusDays(5).toString())
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c3)))
                .andExpect(jsonPath("$.items[2].campaignId", is((int) c4)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("effectiveOn", today.plusDays(10).toString())
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c3)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c4)));

        // Paging sorted by campaignId ASC
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(2)))
                .andExpect(jsonPath("$.totalElements", is(4)))
                .andExpect(jsonPath("$.totalPages", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c2)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c3)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c4)));

        // Resident USER sees OPEN and CLOSED campaigns (c1, c3, c4) and never DRAFT (c2)
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c3)))
                .andExpect(jsonPath("$.items[2].campaignId", is((int) c4)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("status", "CLOSED")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c3)));

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix)
                        .param("effectiveOn", today.toString())
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) c1)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) c3)));
    }

    @Test
    void enforcesAuthenticationAndRoleMatrix() throws Exception {
        LocalDate today = fixtures.today();
        long draftId = fixtures.createCampaign(
                managerToken, codePrefix + "-SEC1", "Sec Draft", null,
                today, today.plusDays(10));
        long openId = fixtures.createCampaign(
                managerToken, codePrefix + "-SEC2", "Sec Open", null,
                today, today.plusDays(10));
        fixtures.openCampaign(managerToken, openId);

        String createJson = objectMapper.writeValueAsString(new CreateContributionCampaignRequest(
                codePrefix + "-FORBID", "Forbidden", null, today, null));
        String updateJson = objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                codePrefix + "-SEC1", "Forbidden", null, today, null, 0L));

        // 401 when unauthenticated or invalid JWT
        for (String token : new String[] { null, "invalid.jwt.token" }) {
            var getList = get("/api/v1/contribution-campaigns");
            var getDetail = get("/api/v1/contribution-campaigns/{id}", draftId);
            var createReq = post("/api/v1/contribution-campaigns")
                    .contentType(MediaType.APPLICATION_JSON).content(createJson);
            var updateReq = put("/api/v1/contribution-campaigns/{id}", draftId)
                    .contentType(MediaType.APPLICATION_JSON).content(updateJson);
            var openReq = post("/api/v1/contribution-campaigns/{id}/open", draftId);
            var closeReq = post("/api/v1/contribution-campaigns/{id}/close", openId);
            if (token != null) {
                getList.header("Authorization", "Bearer " + token);
                getDetail.header("Authorization", "Bearer " + token);
                createReq.header("Authorization", "Bearer " + token);
                updateReq.header("Authorization", "Bearer " + token);
                openReq.header("Authorization", "Bearer " + token);
                closeReq.header("Authorization", "Bearer " + token);
            }
            mvc.perform(getList).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));
            mvc.perform(getDetail).andExpect(status().isUnauthorized());
            mvc.perform(createReq).andExpect(status().isUnauthorized());
            mvc.perform(updateReq).andExpect(status().isUnauthorized());
            mvc.perform(openReq).andExpect(status().isUnauthorized());
            mvc.perform(closeReq).andExpect(status().isUnauthorized());
        }

        // 403 for ADMIN, PENDING_VERIFICATION (registered), and PENDING_VERIFICATION with MANAGER/USER role
        String pendingRegisteredToken = fixtures.createPendingAccountToken();
        String pendingManagerToken = fixtures.createPendingAccountWithRoleToken("MANAGER", "pendmgr");
        String pendingUserToken = fixtures.createPendingAccountWithRoleToken("USER", "pendusr");
        for (String deniedToken : List.of(adminToken, pendingRegisteredToken, pendingManagerToken, pendingUserToken)) {
            mvc.perform(get("/api/v1/contribution-campaigns")
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                    .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));
            mvc.perform(get("/api/v1/contribution-campaigns/{id}", openId)
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/contribution-campaigns")
                            .header("Authorization", "Bearer " + deniedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createJson))
                    .andExpect(status().isForbidden());
            mvc.perform(put("/api/v1/contribution-campaigns/{id}", draftId)
                            .header("Authorization", "Bearer " + deniedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateJson))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", draftId)
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", openId)
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isForbidden());
        }

        // Active USER can read OPEN/CLOSED campaigns (DRAFT hidden -> 404 / empty page), 403 on all writes
        long closedId = fixtures.createCampaign(
                managerToken, codePrefix + "-SEC3", "Sec Closed", null,
                today, today.plusDays(10));
        fixtures.openCampaign(managerToken, closedId);
        fixtures.closeCampaign(managerToken, closedId);

        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix + "-SEC")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) openId)))
                .andExpect(jsonPath("$.items[1].campaignId", is((int) closedId)));
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix + "-SEC")
                        .param("status", "DRAFT")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)))
                .andExpect(jsonPath("$.items.length()", is(0)));
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", openId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId", is((int) openId)))
                .andExpect(jsonPath("$.status", is("OPEN")));
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", closedId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId", is((int) closedId)))
                .andExpect(jsonPath("$.status", is("CLOSED")));
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", draftId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", openId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // Dual-role MANAGER + USER retains full staff read visibility (including DRAFT)
        String dualRoleToken = fixtures.createActiveAccountWithRoles(
                List.of("MANAGER", "USER"), "mgrusr").token();
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + dualRoleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DRAFT")));
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("campaignCode", codePrefix + "-SEC")
                        .param("status", "DRAFT")
                        .header("Authorization", "Bearer " + dualRoleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].campaignId", is((int) draftId)));

        // ACCOUNTANT can read, but gets 403 on all write endpoints
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", draftId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", openId)
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isForbidden());

        // DISABLED manager's existing token is rejected by JwtAuthenticationFilter (401) and cannot re-login (403)
        var disabledManager = fixtures.createActiveAccount("MANAGER", "mgr2");
        fixtures.disableAccount(adminToken, disabledManager.accountId());
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + disabledManager.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", disabledManager.username(),
                                "password", disabledManager.password()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    void mapsValidationBadRequestNotFoundUnprocessableAndDuplicateCodeErrorsProperly() throws Exception {
        LocalDate today = fixtures.today();
        long draftId = fixtures.createCampaign(
                managerToken, codePrefix + "-ERR", "Error Check", null,
                today, today.plusDays(10));

        // 400 VALIDATION_FAILED
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignCode\":\"  \",\"campaignName\":\"\",\"startsOn\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.errors.campaignCode", notNullValue()))
                .andExpect(jsonPath("$.errors.campaignName", notNullValue()))
                .andExpect(jsonPath("$.errors.startsOn", notNullValue()));

        mvc.perform(put("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignCode\":\"" + "A".repeat(41) + "\","
                                + "\"campaignName\":\"" + "B".repeat(201) + "\","
                                + "\"description\":\"" + "C".repeat(501) + "\","
                                + "\"startsOn\":\"" + today + "\",\"version\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.errors.campaignCode", notNullValue()))
                .andExpect(jsonPath("$.errors.campaignName", notNullValue()))
                .andExpect(jsonPath("$.errors.description", notNullValue()))
                .andExpect(jsonPath("$.errors.version", notNullValue()));

        // 400 INVALID_REQUEST_BODY
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));

        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignCode\":\"BAD-DATE\",\"campaignName\":\"Test\",\"startsOn\":\"2026-02-30\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_REQUEST_BODY")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_REQUEST_BODY")));

        // 400 TYPE_MISMATCH
        mvc.perform(get("/api/v1/contribution-campaigns/not-a-number")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")))
                .andExpect(jsonPath("$.errorCode", is("TYPE_MISMATCH")));
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("status", "UNKNOWN_STATUS")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")));
        mvc.perform(get("/api/v1/contribution-campaigns")
                        .param("effectiveOn", "2026-02-30")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("TYPE_MISMATCH")));

        // 404 NOT_FOUND
        long missingId = 999_999_999L;
        mvc.perform(get("/api/v1/contribution-campaigns/{id}", missingId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")))
                .andExpect(jsonPath("$.errorCode", is("NOT_FOUND")));
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", missingId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-MISS", "Missing", null, today, null, 0L))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", missingId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
        mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", missingId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));

        // 422 INVALID_PAGE
        mvc.perform(get("/api/v1/contribution-campaigns").param("page", "-1")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_PAGE")));
        mvc.perform(get("/api/v1/contribution-campaigns").param("size", "0")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")));
        mvc.perform(get("/api/v1/contribution-campaigns").param("size", "101")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_PAGE")));

        // 422 INVALID_CAMPAIGN_DATES on create and update
        mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateContributionCampaignRequest(
                                codePrefix + "-BAD1", "Bad Dates", null, today, today))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_CAMPAIGN_DATES")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_CAMPAIGN_DATES")));

        mvc.perform(put("/api/v1/contribution-campaigns/{id}", draftId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix + "-ERR", "Bad Dates", null, today, today.minusDays(1), 0L))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_CAMPAIGN_DATES")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_CAMPAIGN_DATES")));

        // 409 CAMPAIGN_CODE_EXISTS (case-insensitive & trimmed) on create and update without SQL leaks
        MvcResult dupCreate = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateContributionCampaignRequest(
                                "  " + codePrefix.toLowerCase() + "-err ", "Duplicate", null, today, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_CODE_EXISTS")))
                .andExpect(jsonPath("$.detail", not(containsString("contribution_campaign"))))
                .andExpect(jsonPath("$.detail", not(containsString("uq_campaign_code"))))
                .andReturn();
        assertFalse(dupCreate.getResponse().getContentAsString().contains("SQL"));

        long secondId = fixtures.createCampaign(
                managerToken, codePrefix + "-ERR2", "Second", null, today, null);
        mvc.perform(put("/api/v1/contribution-campaigns/{id}", secondId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateContributionCampaignRequest(
                                codePrefix.toLowerCase() + "-err", "Second Updated", null, today, null, 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("CAMPAIGN_CODE_EXISTS")));

        // Parallel duplicate code race on MySQL
        String raceCode = codePrefix + "-RACE";
        String racePayload = objectMapper.writeValueAsString(new CreateContributionCampaignRequest(
                raceCode, "Race Campaign", null, today, null));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> f1 = pool.submit(() -> {
                ready.countDown();
                assertTrue(go.await(10, TimeUnit.SECONDS));
                return mvc.perform(post("/api/v1/contribution-campaigns")
                                .header("Authorization", "Bearer " + managerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(racePayload))
                        .andReturn();
            });
            Future<MvcResult> f2 = pool.submit(() -> {
                ready.countDown();
                assertTrue(go.await(10, TimeUnit.SECONDS));
                return mvc.perform(post("/api/v1/contribution-campaigns")
                                .header("Authorization", "Bearer " + managerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(racePayload))
                        .andReturn();
            });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            MvcResult r1 = f1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = f2.get(15, TimeUnit.SECONDS);

            List<MvcResult> results = List.of(r1, r2);
            List<MvcResult> createdResults = results.stream()
                    .filter(r -> r.getResponse().getStatus() == 201)
                    .toList();
            List<MvcResult> conflictResults = results.stream()
                    .filter(r -> r.getResponse().getStatus() == 409)
                    .toList();
            assertEquals(1, createdResults.size(), "Expected exactly one 201 Created in parallel race");
            assertEquals(1, conflictResults.size(), "Expected exactly one 409 Conflict in parallel race");
            fixtures.trackCampaign(campaignIdOf(createdResults.getFirst()));

            JsonNode conflictBody = objectMapper.readTree(
                    conflictResults.getFirst().getResponse().getContentAsString());
            assertEquals("DUPLICATE_RESOURCE", conflictBody.path("code").asText());
            assertEquals("CAMPAIGN_CODE_EXISTS", conflictBody.path("errorCode").asText());
            assertFalse(conflictBody.toString().contains("uq_campaign_code"));
            assertFalse(conflictBody.toString().contains("contribution_campaign"));
        }
    }

    @Test
    void trimsCampaignCodeBeforeBeanValidationOnCreateAndUpdate() throws Exception {
        LocalDate today = fixtures.today();
        String code40 = paddedUniqueCode(40, 'A');
        String updatedCode40 = paddedUniqueCode(40, 'B');
        String code41 = paddedUniqueCode(41, 'C');
        assertEquals(40, code40.length());
        assertEquals(40, updatedCode40.length());
        assertEquals(41, code41.length());

        // Raw JSON with 40-char code padded by whitespace passes @Size(max = 40) and persists 40 chars
        MvcResult created = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(campaignPayloadJson("  " + code40 + "  ", "Trimmed Code 40", today, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignCode", is(code40)))
                .andExpect(jsonPath("$.version", is(0)))
                .andReturn();

        long id = campaignIdOf(created);
        ContributionCampaign persistedAfterCreate = campaigns.findById(id).orElseThrow();
        assertEquals(code40, persistedAfterCreate.getCode());
        assertEquals(40, persistedAfterCreate.getCode().length());

        mvc.perform(put("/api/v1/contribution-campaigns/{id}", id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(campaignPayloadJson("  " + updatedCode40 + "  ", "Trimmed Update 40", today, 0L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignCode", is(updatedCode40)))
                .andExpect(jsonPath("$.version", is(1)));

        ContributionCampaign persistedAfterUpdate = campaigns.findById(id).orElseThrow();
        assertEquals(updatedCode40, persistedAfterUpdate.getCode());
        assertEquals(40, persistedAfterUpdate.getCode().length());

        // 41 chars after trim (with surrounding whitespace) fails @Size(max = 40) on POST and PUT
        assertCampaignCodeValidationError("  " + code41 + "  ", "Too Long Create", today, null, null);
        assertCampaignCodeValidationError("  " + code41 + "  ", "Too Long Update", today, id, 1L);

        // Whitespace-only campaignCode trims to "" and still fails @NotBlank on POST and PUT
        assertCampaignCodeValidationError("   ", "Blank Create", today, null, null);
        assertCampaignCodeValidationError("   ", "Blank Update", today, id, 1L);

        assertEquals(updatedCode40, campaigns.findById(id).orElseThrow().getCode());
    }

    private void assertCampaignCodeValidationError(
            String rawCampaignCode, String campaignName, LocalDate startsOn, Long campaignId, Long version)
            throws Exception {
        var request = campaignId == null
                ? post("/api/v1/contribution-campaigns")
                : put("/api/v1/contribution-campaigns/{id}", campaignId);
        mvc.perform(request
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(campaignPayloadJson(rawCampaignCode, campaignName, startsOn, version)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.errors.campaignCode", notNullValue()));
    }

    private String paddedUniqueCode(int targetLength, char fill) {
        String prefix = codePrefix + "-";
        return prefix + String.valueOf(fill).repeat(targetLength - prefix.length());
    }

    private String campaignPayloadJson(
            String rawCampaignCode, String campaignName, LocalDate startsOn, Long version) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("campaignCode", rawCampaignCode);
        payload.put("campaignName", campaignName);
        payload.put("startsOn", startsOn.toString());
        if (version != null) {
            payload.put("version", version);
        }
        return objectMapper.writeValueAsString(payload);
    }

    private long campaignIdOf(MvcResult result) throws Exception {
        long id = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("campaignId").asLong();
        fixtures.trackCampaign(id);
        return id;
    }
}

package com.project.bluemoon.contribution.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.contribution.dto.request.CreateContributionCampaignRequest;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.shared.time.TimeConstants;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StreamUtils;

/**
 * Contribution test helper that interacts with Identity and Residency strictly through
 * public HTTP endpoints, {@link ContributionCampaignRepository}, and SQL fixtures under
 * {@code src/test/resources/contribution/}.
 */
public final class ContributionTestFixtures {

    private static final String SQL_INSERT_PERSON = loadSql("contribution/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("contribution/insert_active_account.sql");
    private static final String SQL_INSERT_PENDING_ACCOUNT = loadSql("contribution/insert_pending_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("contribution/insert_user_role.sql");
    private static final String SQL_DELETE_CAMPAIGN_BY_ID = loadSql("contribution/delete_campaign_by_id.sql");
    private static final String SQL_DELETE_CAMPAIGNS_BY_ACCOUNT =
            loadSql("contribution/delete_campaigns_by_account.sql");
    private static final String SQL_FIND_CAMPAIGN_IDS_BY_ACCOUNT =
            loadSql("contribution/find_campaign_ids_by_account.sql");
    private static final String SQL_FIND_NOTIFICATION_MESSAGE_IDS_BY_CAMPAIGN =
            loadSql("contribution/find_notification_message_ids_by_campaign.sql");
    private static final String SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_MESSAGE =
            loadSql("contribution/delete_notification_recipients_by_message.sql");
    private static final String SQL_DELETE_NOTIFICATION_TARGETS_BY_MESSAGE =
            loadSql("contribution/delete_notification_targets_by_message.sql");
    private static final String SQL_DELETE_NOTIFICATION_MESSAGE_BY_ID =
            loadSql("contribution/delete_notification_message_by_id.sql");
    private static final String SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_ACCOUNT =
            loadSql("contribution/delete_notification_recipients_by_account.sql");
    private static final String SQL_COUNT_NOTIFICATION_RECIPIENTS_BY_ACCOUNT_AND_CAMPAIGN =
            loadSql("contribution/count_notification_recipients_by_account_and_campaign.sql");
    private static final String SQL_DELETE_HOUSEHOLD_OCCUPANCIES =
            loadSql("contribution/delete_household_occupancies_by_household.sql");
    private static final String SQL_DELETE_HOUSEHOLD_OCCUPANCY_CHANGES =
            loadSql("contribution/delete_household_occupancy_changes_by_household.sql");
    private static final String SQL_DELETE_HOUSEHOLD_MEMBERSHIPS =
            loadSql("contribution/delete_household_memberships_by_household.sql");
    private static final String SQL_DELETE_HOUSEHOLD_CHANGES =
            loadSql("contribution/delete_household_changes_by_household.sql");
    private static final String SQL_DELETE_HOUSEHOLD_BY_ID = loadSql("contribution/delete_household_by_id.sql");
    private static final String SQL_DELETE_PARKING_CARDS = loadSql("residency/delete_parking_cards_by_household.sql");
    private static final String SQL_DELETE_PERSON_LOCKS =
            loadSql("contribution/delete_person_locks_by_target.sql");
    private static final String SQL_DELETE_REFRESH_TOKENS =
            loadSql("contribution/delete_refresh_tokens_by_account.sql");
    private static final String SQL_DELETE_AUDIT_LOGS =
            loadSql("contribution/delete_audit_logs_by_actor.sql");
    private static final String SQL_DELETE_VERIFICATION_REQUESTS =
            loadSql("contribution/delete_verification_requests_by_account.sql");
    private static final String SQL_DELETE_USER_ROLES =
            loadSql("contribution/delete_user_roles_by_account.sql");
    private static final String SQL_DELETE_ACCOUNT = loadSql("contribution/delete_account_by_id.sql");
    private static final String SQL_DELETE_PERSON = loadSql("contribution/delete_person_by_id.sql");

    private final MockMvc mvc;
    private final ObjectMapper mapper;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final ContributionCampaignRepository campaigns;

    private final String suffix = UUID.randomUUID().toString().replace("-", "");
    private final Set<Long> trackedPersonIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedAccountIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedHouseholdIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedCampaignIds = ConcurrentHashMap.newKeySet();

    public ContributionTestFixtures(MockMvc mvc,
                                    ObjectMapper mapper,
                                    JdbcTemplate jdbc,
                                    PasswordEncoder passwordEncoder,
                                    TransactionTemplate transactionTemplate,
                                    Clock clock,
                                    ContributionCampaignRepository campaigns) {
        this.mvc = mvc;
        this.mapper = mapper;
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.campaigns = campaigns;
    }

    public String suffix() {
        return suffix;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
    }

    public AccountHandle createActiveAccount(String roleCode, String label) throws Exception {
        return createActiveAccountWithRoles(List.of(roleCode), label);
    }

    public AccountHandle createActiveAccountWithRoles(List<String> roleCodes, String label) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = ("con_" + label + "_" + shortId).toLowerCase();
        String password = UUID.randomUUID().toString().substring(0, 16);
        long personId = insertPerson("Contribution " + label + " " + shortId);
        long accountId = insertActiveAccount(personId, username, passwordEncoder.encode(password));
        for (String roleCode : roleCodes) {
            jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);
        }
        String token = login(username, password);
        return new AccountHandle(accountId, personId, username, password, token);
    }

    public String createPendingAccountToken() throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "con_pending_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
        MvcResult registered = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "claimedFullName", "Pending Contributor " + shortId))))
                .andReturn();
        assertEquals(201, registered.getResponse().getStatus(),
                "Register failed: " + registered.getResponse().getContentAsString());
        String token = login(username, password);
        MvcResult me = mvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertEquals(200, me.getResponse().getStatus());
        long accountId = mapper.readTree(me.getResponse().getContentAsString()).path("accountId").asLong();
        trackedAccountIds.add(accountId);
        return token;
    }

    public String createPendingAccountWithRoleToken(String roleCode, String label) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = ("con_pend_" + label + "_" + shortId).toLowerCase();
        String password = UUID.randomUUID().toString().substring(0, 16);
        long accountId = insertPendingAccount(username, passwordEncoder.encode(password));
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);
        return login(username, password);
    }

    public long createPendingUserAccount(String label) {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = ("con_pend_" + label + "_" + shortId).toLowerCase();
        String password = UUID.randomUUID().toString().substring(0, 16);
        long accountId = insertPendingAccount(username, passwordEncoder.encode(password));
        jdbc.update(SQL_INSERT_USER_ROLE, accountId, "USER");
        return accountId;
    }

    public int countNotificationRecipientsForCampaign(long accountId, long campaignId) {
        Integer count = jdbc.queryForObject(
                SQL_COUNT_NOTIFICATION_RECIPIENTS_BY_ACCOUNT_AND_CAMPAIGN,
                Integer.class,
                accountId,
                campaignId);
        return count != null ? count : 0;
    }

    public int countNotificationMessagesForCampaign(long campaignId) {
        return jdbc.queryForList(SQL_FIND_NOTIFICATION_MESSAGE_IDS_BY_CAMPAIGN, Long.class, campaignId).size();
    }

    public void disableAccount(String adminToken, long accountId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/admin/accounts/{id}/disable", accountId)
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Contribution security test"))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Disable failed: " + result.getResponse().getContentAsString());
    }

    public String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Login failed for " + username + ": " + result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString()).path("accessToken").asText();
    }

    public long createPerson(String actorToken, String fullName) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + actorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("fullName", fullName))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Create person failed: " + result.getResponse().getContentAsString());
        long personId = mapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
        trackedPersonIds.add(personId);
        return personId;
    }

    public HouseholdHandle createHousehold(
            String managerToken, String householdCode, long headPersonId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "householdCode", householdCode,
                                "headPersonId", headPersonId,
                                "validFrom", validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Create household failed: " + result.getResponse().getContentAsString());
        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        long householdId = body.path("householdId").asLong();
        long headMembershipId = body.path("headMembershipId").asLong();
        trackedHouseholdIds.add(householdId);
        return new HouseholdHandle(householdId, headMembershipId);
    }

    public long addHouseholdMember(
            String managerToken,
            long householdId,
            long personId,
            LocalDate validFrom,
            String relationshipToHead) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("personId", personId);
        payload.put("validFrom", validFrom);
        payload.put("relationshipToHead", relationshipToHead);
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(payload)))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Add member failed: " + result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString()).path("membershipId").asLong();
    }

    public void transferHouseholdHead(
            String managerToken, long householdId, long newHeadMembershipId, LocalDate transferDate)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "newHeadMembershipId", newHeadMembershipId,
                                "transferDate", transferDate))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Transfer head failed: " + result.getResponse().getContentAsString());
    }

    public void closeHousehold(String managerToken, long householdId, LocalDate closedOn) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("closedOn", closedOn))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Close household failed: " + result.getResponse().getContentAsString());
    }

    public long createCampaign(
            String managerToken,
            String code,
            String name,
            String description,
            LocalDate startsOn,
            LocalDate endsOn) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/contribution-campaigns")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateContributionCampaignRequest(
                                code, name, description, startsOn, endsOn))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus(),
                "Create campaign failed: " + result.getResponse().getContentAsString());
        long campaignId = mapper.readTree(result.getResponse().getContentAsString())
                .path("campaignId").asLong();
        trackedCampaignIds.add(campaignId);
        return campaignId;
    }

    public void openCampaign(String managerToken, long campaignId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/contribution-campaigns/{id}/open", campaignId)
                        .header("Authorization", "Bearer " + managerToken))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Open campaign failed: " + result.getResponse().getContentAsString());
    }

    public void closeCampaign(String managerToken, long campaignId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/contribution-campaigns/{id}/close", campaignId)
                        .header("Authorization", "Bearer " + managerToken))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Close campaign failed: " + result.getResponse().getContentAsString());
    }

    public void trackCampaign(long campaignId) {
        if (campaignId > 0) {
            trackedCampaignIds.add(campaignId);
        }
    }

    public void trackHousehold(long householdId) {
        if (householdId > 0) {
            trackedHouseholdIds.add(householdId);
        }
    }

    public void trackPerson(long personId) {
        if (personId > 0) {
            trackedPersonIds.add(personId);
        }
    }

    public ContributionCampaignRepository campaigns() {
        return campaigns;
    }

    public void cleanup() {
        transactionTemplate.executeWithoutResult(status -> {
            List<Long> accountIds = new ArrayList<>(trackedAccountIds);
            Set<Long> allCampaignIds = new LinkedHashSet<>(trackedCampaignIds);
            for (Long accountId : accountIds) {
                allCampaignIds.addAll(jdbc.queryForList(
                        SQL_FIND_CAMPAIGN_IDS_BY_ACCOUNT, Long.class, accountId, accountId, accountId));
            }

            Set<Long> messageIds = new LinkedHashSet<>();
            for (Long campaignId : allCampaignIds) {
                messageIds.addAll(jdbc.queryForList(
                        SQL_FIND_NOTIFICATION_MESSAGE_IDS_BY_CAMPAIGN, Long.class, campaignId));
            }
            for (Long messageId : messageIds) {
                jdbc.update(SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_MESSAGE, messageId);
                jdbc.update(SQL_DELETE_NOTIFICATION_TARGETS_BY_MESSAGE, messageId);
                jdbc.update(SQL_DELETE_NOTIFICATION_MESSAGE_BY_ID, messageId);
            }
            for (Long accountId : accountIds) {
                jdbc.update(SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_ACCOUNT, accountId);
            }

            for (Long campaignId : allCampaignIds) {
                jdbc.update(SQL_DELETE_CAMPAIGN_BY_ID, campaignId);
            }
            for (Long accountId : accountIds) {
                jdbc.update(SQL_DELETE_CAMPAIGNS_BY_ACCOUNT, accountId, accountId, accountId);
            }

            List<Long> householdIds = new ArrayList<>(trackedHouseholdIds);
            for (Long householdId : householdIds) {
                jdbc.update(SQL_DELETE_PARKING_CARDS, householdId);
                jdbc.update(SQL_DELETE_HOUSEHOLD_OCCUPANCIES, householdId);
                jdbc.update(SQL_DELETE_HOUSEHOLD_OCCUPANCY_CHANGES, householdId);
                jdbc.update(SQL_DELETE_HOUSEHOLD_MEMBERSHIPS, householdId);
                jdbc.update(SQL_DELETE_HOUSEHOLD_CHANGES, householdId);
                jdbc.update(SQL_DELETE_HOUSEHOLD_BY_ID, householdId);
            }

            List<Long> personIds = new ArrayList<>(trackedPersonIds);
            for (Long personId : personIds) {
                jdbc.update(SQL_DELETE_PERSON_LOCKS, personId);
            }

            for (Long accountId : accountIds) {
                jdbc.update(SQL_DELETE_REFRESH_TOKENS, accountId);
                jdbc.update(SQL_DELETE_AUDIT_LOGS, accountId);
                jdbc.update(SQL_DELETE_VERIFICATION_REQUESTS, accountId);
                jdbc.update(SQL_DELETE_USER_ROLES, accountId);
            }
            for (Long accountId : accountIds) {
                jdbc.update(SQL_DELETE_ACCOUNT, accountId);
            }

            for (Long personId : personIds) {
                jdbc.update(SQL_DELETE_PERSON, personId);
            }
        });
    }

    private long insertPerson(String fullName) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(SQL_INSERT_PERSON, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, fullName);
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Failed to insert test person");
        }
        long personId = key.longValue();
        trackedPersonIds.add(personId);
        return personId;
    }

    private long insertActiveAccount(long personId, String username, String encodedPassword) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    SQL_INSERT_ACTIVE_ACCOUNT, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, personId);
            ps.setString(2, username);
            ps.setString(3, encodedPassword);
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Failed to insert test user_account");
        }
        long accountId = key.longValue();
        trackedAccountIds.add(accountId);
        return accountId;
    }

    private long insertPendingAccount(String username, String encodedPassword) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    SQL_INSERT_PENDING_ACCOUNT, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, encodedPassword);
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Failed to insert pending test user_account");
        }
        long accountId = key.longValue();
        trackedAccountIds.add(accountId);
        return accountId;
    }

    private static String loadSql(String classpathLocation) {
        try (var stream = new ClassPathResource(classpathLocation).getInputStream()) {
            return StreamUtils.copyToString(stream, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load SQL fixture: " + classpathLocation, ex);
        }
    }

    public record AccountHandle(long accountId, long personId, String username, String password, String token) {
    }

    public record HouseholdHandle(long householdId, long headMembershipId) {
    }
}

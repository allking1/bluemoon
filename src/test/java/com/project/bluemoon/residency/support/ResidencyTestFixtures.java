package com.project.bluemoon.residency.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.ResidencyLockType;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.shared.time.TimeConstants;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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
 * Residency test helper that interacts with Identity and Property strictly through
 * public HTTP endpoints and Residency SQL fixture scripts under {@code src/test/resources/residency/}.
 */
public final class ResidencyTestFixtures {

    private static final String SQL_INSERT_PERSON = loadSql("residency/insert_person.sql");
    private static final String SQL_INSERT_ACTIVE_ACCOUNT = loadSql("residency/insert_active_account.sql");
    private static final String SQL_INSERT_USER_ROLE = loadSql("residency/insert_user_role.sql");
    private static final String SQL_DELETE_PARKING_CARDS = loadSql("residency/delete_parking_cards_by_household.sql");
    private static final String SQL_DELETE_UNIT = loadSql("residency/delete_unit_by_id.sql");
    private static final String SQL_FIND_NOTIFICATION_MESSAGE_IDS_BY_ACCOUNT =
            loadSql("residency/find_notification_message_ids_by_account.sql");
    private static final String SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_ACCOUNT =
            loadSql("residency/delete_notification_recipients_by_account.sql");
    private static final String SQL_DELETE_ORPHANED_NOTIFICATION_TARGETS =
            loadSql("residency/delete_orphaned_notification_targets_by_message.sql");
    private static final String SQL_DELETE_ORPHANED_NOTIFICATION_MESSAGE =
            loadSql("residency/delete_orphaned_notification_message_by_id.sql");
    private static final String SQL_DELETE_REFRESH_TOKENS = loadSql("residency/delete_refresh_tokens_by_account.sql");
    private static final String SQL_DELETE_AUDIT_LOGS = loadSql("residency/delete_audit_logs_by_actor.sql");
    private static final String SQL_DELETE_VERIFICATION_REQUESTS =
            loadSql("residency/delete_verification_requests_by_account.sql");
    private static final String SQL_DELETE_USER_ROLES = loadSql("residency/delete_user_roles_by_account.sql");
    private static final String SQL_DELETE_ACCOUNT = loadSql("residency/delete_account_by_id.sql");
    private static final String SQL_DELETE_PERSON = loadSql("residency/delete_person_by_id.sql");

    private final MockMvc mvc;
    private final ObjectMapper mapper;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdChangeRepository householdChanges;
    private final HouseholdOccupancyRepository occupancies;
    private final HouseholdOccupancyChangeRepository occupancyChanges;
    private final ResidencyLockRepository residencyLocks;

    private final String suffix = UUID.randomUUID().toString().replace("-", "");
    private final Set<Long> trackedPersonIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedAccountIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedUnitIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> trackedHouseholdIds = ConcurrentHashMap.newKeySet();

    public ResidencyTestFixtures(MockMvc mvc,
                                 ObjectMapper mapper,
                                 JdbcTemplate jdbc,
                                 PasswordEncoder passwordEncoder,
                                 TransactionTemplate transactionTemplate,
                                 Clock clock,
                                 HouseholdRepository households,
                                 HouseholdMembershipRepository memberships,
                                 HouseholdChangeRepository householdChanges,
                                 HouseholdOccupancyRepository occupancies,
                                 HouseholdOccupancyChangeRepository occupancyChanges,
                                 ResidencyLockRepository residencyLocks) {
        this.mvc = mvc;
        this.mapper = mapper;
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.households = households;
        this.memberships = memberships;
        this.householdChanges = householdChanges;
        this.occupancies = occupancies;
        this.occupancyChanges = occupancyChanges;
        this.residencyLocks = residencyLocks;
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
        long personId = insertPerson("Residency " + label + " " + shortId);
        return createActiveAccountForPerson(personId, roleCodes, label);
    }

    public AccountHandle createActiveAccountForPerson(
            long personId, List<String> roleCodes, String label) throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = ("res_" + label + "_" + shortId).toLowerCase();
        String password = UUID.randomUUID().toString();
        long accountId = insertActiveAccount(personId, username, passwordEncoder.encode(password));
        for (String roleCode : roleCodes) {
            jdbc.update(SQL_INSERT_USER_ROLE, accountId, roleCode);
        }
        String token = login(username, password);
        return new AccountHandle(accountId, personId, username, password, token);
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

    public String createPendingAccountToken() throws Exception {
        String shortId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String username = "res_pending_" + shortId;
        String password = UUID.randomUUID().toString().substring(0, 16);
        MvcResult registered = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "claimedFullName", "Pending Resident " + shortId))))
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

    public void disableAccount(String adminToken, long accountId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/admin/accounts/{id}/disable", accountId)
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Residency security test"))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(),
                "Disable failed: " + result.getResponse().getContentAsString());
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

    public long createUnit(String managerToken, String unitCode, UnitType unitType, boolean activate)
            throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitCode", unitCode,
                                "floorNumber", 1,
                                "unitType", unitType.name(),
                                "billableAreaM2", new BigDecimal("70.00")))))
                .andReturn();
        assertEquals(201, created.getResponse().getStatus(),
                "Create unit failed: " + created.getResponse().getContentAsString());
        long unitId = mapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        trackedUnitIds.add(unitId);
        if (activate) {
            MvcResult activated = mvc.perform(post("/api/v1/units/{id}/activate", unitId)
                            .header("Authorization", "Bearer " + managerToken))
                    .andReturn();
            assertEquals(200, activated.getResponse().getStatus(),
                    "Activate unit failed: " + activated.getResponse().getContentAsString());
        }
        return unitId;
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

    public void trackUnit(long unitId) {
        if (unitId > 0) {
            trackedUnitIds.add(unitId);
        }
    }

    public void cleanup() {
        transactionTemplate.executeWithoutResult(status -> {
            Set<Long> allHouseholdIds = new LinkedHashSet<>(trackedHouseholdIds);
            if (!trackedAccountIds.isEmpty()) {
                households.findByCreatedByAccountIdIn(trackedAccountIds).stream()
                        .map(Household::getId)
                        .forEach(allHouseholdIds::add);
            }
            if (!allHouseholdIds.isEmpty()) {
                allHouseholdIds.forEach(id -> jdbc.update(SQL_DELETE_PARKING_CARDS, id));
                occupancies.deleteAllInBatch(occupancies.findByHousehold_IdIn(allHouseholdIds));
                occupancyChanges.deleteAllInBatch(occupancyChanges.findByHousehold_IdIn(allHouseholdIds));
                memberships.deleteAllInBatch(memberships.findByHousehold_IdIn(allHouseholdIds));
                householdChanges.deleteAllInBatch(householdChanges.findByHousehold_IdIn(allHouseholdIds));
                households.deleteAllByIdInBatch(allHouseholdIds);
            }
            if (!trackedPersonIds.isEmpty()) {
                residencyLocks.deleteByIdLockTypeAndIdTargetIdIn(ResidencyLockType.PERSON, trackedPersonIds);
            }
            if (!trackedUnitIds.isEmpty()) {
                residencyLocks.deleteByIdLockTypeAndIdTargetIdIn(ResidencyLockType.UNIT, trackedUnitIds);
            }

            List<Long> unitIds = new ArrayList<>(trackedUnitIds);
            for (Long unitId : unitIds) {
                jdbc.update(SQL_DELETE_UNIT, unitId);
            }

            List<Long> accountIds = new ArrayList<>(trackedAccountIds);
            Set<Long> notificationMessageIds = new LinkedHashSet<>();
            for (Long accountId : accountIds) {
                notificationMessageIds.addAll(jdbc.queryForList(
                        SQL_FIND_NOTIFICATION_MESSAGE_IDS_BY_ACCOUNT, Long.class, accountId));
                jdbc.update(SQL_DELETE_NOTIFICATION_RECIPIENTS_BY_ACCOUNT, accountId);
            }
            for (Long messageId : notificationMessageIds) {
                jdbc.update(SQL_DELETE_ORPHANED_NOTIFICATION_TARGETS, messageId);
                jdbc.update(SQL_DELETE_ORPHANED_NOTIFICATION_MESSAGE, messageId);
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

            List<Long> personIds = new ArrayList<>(trackedPersonIds);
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

    private static String loadSql(String classpathLocation) {
        try (var stream = new ClassPathResource(classpathLocation).getInputStream()) {
            return StreamUtils.copyToString(stream, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load SQL fixture: " + classpathLocation, ex);
        }
    }

    public record AccountHandle(long accountId, long personId, String username, String password, String token) {
    }
}

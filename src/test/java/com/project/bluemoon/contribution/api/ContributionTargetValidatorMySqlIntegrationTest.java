package com.project.bluemoon.contribution.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.contribution.service.ContributionErrors;
import com.project.bluemoon.contribution.support.ContributionTestFixtures;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StreamUtils;

@SpringBootTest
@AutoConfigureMockMvc
class ContributionTargetValidatorMySqlIntegrationTest {

    private static final String SQL_LOCK_HOUSEHOLD_FOR_UPDATE =
            loadSql("contribution/lock_household_for_update.sql");
    private static final String SQL_CLOSE_HOUSEHOLD_FOR_TEST =
            loadSql("contribution/close_household_for_test.sql");
    private static final String SQL_END_OPEN_MEMBERSHIPS_FOR_TEST =
            loadSql("contribution/end_open_memberships_for_test.sql");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private ContributionCampaignRepository campaigns;
    @Autowired private ContributionTargetValidator validator;

    private ContributionTestFixtures fixtures;
    private long managerAccountId;
    private String managerToken;
    private String prefix;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ContributionTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock, campaigns);
        prefix = "BM16-" + fixtures.suffix().substring(0, 8);
        ContributionTestFixtures.AccountHandle manager = fixtures.createActiveAccount("MANAGER", "bm016");
        managerAccountId = manager.accountId();
        managerToken = manager.token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void validatesCampaignLifecycleAndHalfOpenDateBoundariesAgainstRealMySql() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate startsOn = today.minusDays(5);
        LocalDate endsOn = today.plusDays(10);

        long headId = fixtures.createPerson(managerToken, "Head Bounded " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-H1", headId, today.minusDays(30)).householdId();

        long boundedId = fixtures.createCampaign(
                managerToken, prefix + "-BND", "Bounded Campaign", "Desc", startsOn, endsOn);
        long unboundedId = fixtures.createCampaign(
                managerToken, prefix + "-UNB", "Unbounded Campaign", null, startsOn, null);

        // DRAFT campaign rejected
        ConflictException draftErr = assertThrows(ConflictException.class,
                () -> validateInTx(boundedId, householdId, today));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, draftErr.getCode());

        fixtures.openCampaign(managerToken, boundedId);
        fixtures.openCampaign(managerToken, unboundedId);

        // Campaign [startsOn, endsOn) boundaries
        ConflictException beforeStart = assertThrows(ConflictException.class,
                () -> validateInTx(boundedId, householdId, startsOn.minusDays(1)));
        assertEquals(ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE, beforeStart.getCode());

        ContributionTarget atStart = validateInTx(boundedId, householdId, startsOn);
        assertEquals(boundedId, atStart.campaignId());
        assertEquals(prefix + "-BND", atStart.campaignCode());
        assertEquals(ContributionCampaignStatus.OPEN, atStart.campaignStatus());
        assertEquals(startsOn, atStart.validatedOn());

        ContributionTarget lastValidDay = validateInTx(boundedId, householdId, endsOn.minusDays(1));
        assertEquals(endsOn.minusDays(1), lastValidDay.validatedOn());

        ConflictException atEnd = assertThrows(ConflictException.class,
                () -> validateInTx(boundedId, householdId, endsOn));
        assertEquals(ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE, atEnd.getCode());

        // endsOn == null allows any date >= startsOn
        ContributionTarget openEndTarget = validateInTx(unboundedId, householdId, today.plusYears(1));
        assertNull(openEndTarget.campaignEndsOn());
        assertEquals(today.plusYears(1), openEndTarget.validatedOn());

        // CLOSED campaign rejected
        fixtures.closeCampaign(managerToken, boundedId);
        ConflictException closedErr = assertThrows(ConflictException.class,
                () -> validateInTx(boundedId, householdId, today));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, closedErr.getCode());
    }

    @Test
    void validatesHouseholdBoundariesWithoutOccupancyAfterHeadTransferAndWhenClosed() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate householdStart = today.minusDays(20);
        LocalDate memberStart = today.minusDays(15);
        LocalDate transferDate = today.minusDays(10);
        LocalDate closedOn = today.minusDays(2);

        long originalHeadId = fixtures.createPerson(managerToken, "Original Head " + fixtures.suffix());
        long nextHeadPersonId = fixtures.createPerson(managerToken, "Next Head " + fixtures.suffix());
        String householdCode = prefix + "-HH";
        long householdId = fixtures.createHousehold(
                managerToken, householdCode, originalHeadId, householdStart).householdId();
        long memberMembershipId = fixtures.addHouseholdMember(
                managerToken, householdId, nextHeadPersonId, memberStart, "Con");
        fixtures.transferHouseholdHead(managerToken, householdId, memberMembershipId, transferDate);

        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-HHVAL", "Household Boundary Campaign", null,
                today.minusDays(30), today.plusDays(30));
        fixtures.openCampaign(managerToken, campaignId);

        // Before household startedOn -> rejected
        ConflictException beforeHouseholdStart = assertThrows(ConflictException.class,
                () -> validateInTx(campaignId, householdId, householdStart.minusDays(1)));
        assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, beforeHouseholdStart.getCode());

        // On household startedOn (even without any unit occupancy) -> valid
        ContributionTarget atHouseholdStart = validateInTx(campaignId, householdId, householdStart);
        assertEquals(householdId, atHouseholdStart.householdId());
        assertEquals(householdCode, atHouseholdStart.householdCode());
        assertEquals(householdStart, atHouseholdStart.householdStartedOn());
        assertNull(atHouseholdStart.householdClosedOn());

        // After HEAD_TRANSFER -> householdStartedOn remains earliest HEAD validFrom
        ContributionTarget afterTransfer = validateInTx(campaignId, householdId, transferDate.plusDays(1));
        assertEquals(householdStart, afterTransfer.householdStartedOn());

        // Close household at closedOn: [startedOn, closedOn) remains valid for backdated receipts
        fixtures.closeHousehold(managerToken, householdId, closedOn);

        ContributionTarget beforeClose = validateInTx(campaignId, householdId, closedOn.minusDays(1));
        assertEquals(householdStart, beforeClose.householdStartedOn());
        assertEquals(closedOn, beforeClose.householdClosedOn());
        assertEquals(closedOn.minusDays(1), beforeClose.validatedOn());

        ConflictException atClose = assertThrows(ConflictException.class,
                () -> validateInTx(campaignId, householdId, closedOn));
        assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, atClose.getCode());

        ConflictException afterClose = assertThrows(ConflictException.class,
                () -> validateInTx(campaignId, householdId, closedOn.plusDays(1)));
        assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, afterClose.getCode());
    }

    @Test
    void rejectsMissingCampaignOrHouseholdAndNullReceivedDate() throws Exception {
        LocalDate today = fixtures.today();
        long headId = fixtures.createPerson(managerToken, "Head Missing " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-HMISS", headId, today.minusDays(5)).householdId();
        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-CMISS", "Open Campaign", null,
                today.minusDays(5), today.plusDays(5));
        fixtures.openCampaign(managerToken, campaignId);

        BusinessException nullDate = assertThrows(BusinessException.class,
                () -> validateInTx(campaignId, householdId, null));
        assertEquals(ContributionErrors.INVALID_RECEIVED_DATE, nullDate.getCode());

        assertThrows(ResourceNotFoundException.class,
                () -> validateInTx(999_999_999L, householdId, today));

        assertThrows(ResourceNotFoundException.class,
                () -> validateInTx(campaignId, 999_999_999L, today));
    }

    @Test
    void shareLockInValidationSerializesConcurrentCampaignCloseOnMySql() throws Exception {
        LocalDate today = fixtures.today();
        long headId = fixtures.createPerson(managerToken, "Head Conc " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-HCONC", headId, today.minusDays(10)).householdId();
        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-CONC", "Concurrent Share vs Close", null,
                today.minusDays(10), today.plusDays(10));
        fixtures.openCampaign(managerToken, campaignId);

        CountDownLatch tx1AcquiredShareLock = new CountDownLatch(1);
        CountDownLatch allowTx1Commit = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<ContributionTarget> tx1 = pool.submit(() -> transactionTemplate.execute(status -> {
                ContributionTarget target = validator.validateForCollection(campaignId, householdId, today);
                tx1AcquiredShareLock.countDown();
                try {
                    assertTrue(allowTx1Commit.await(15, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while holding FOR SHARE lock", ex);
                }
                return target;
            }));

            assertTrue(tx1AcquiredShareLock.await(10, TimeUnit.SECONDS));

            Future<MvcResult> tx2Close = pool.submit(() -> mvc.perform(
                            post("/api/v1/contribution-campaigns/{id}/close", campaignId)
                                    .header("Authorization", "Bearer " + managerToken))
                    .andReturn());

            Thread.sleep(300);
            assertFalse(tx2Close.isDone(),
                    "close() (FOR UPDATE) must wait while collection transaction holds FOR SHARE");

            allowTx1Commit.countDown();
            ContributionTarget validated = tx1.get(15, TimeUnit.SECONDS);
            MvcResult closeResult = tx2Close.get(15, TimeUnit.SECONDS);

            assertEquals(ContributionCampaignStatus.OPEN, validated.campaignStatus());
            assertEquals(200, closeResult.getResponse().getStatus());
            assertEquals("CLOSED", mapper.readTree(closeResult.getResponse().getContentAsString())
                    .path("status").asText());
        } finally {
            allowTx1Commit.countDown();
        }

        ConflictException afterClose = assertThrows(ConflictException.class,
                () -> validateInTx(campaignId, householdId, today));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, afterClose.getCode());
    }

    @Test
    void shareLockInValidationSerializesConcurrentHouseholdCloseOnMySql() throws Exception {
        LocalDate receivedOn = fixtures.today();
        long headId = fixtures.createPerson(managerToken, "Head HH Share " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-HHSC", headId, receivedOn.minusDays(10)).householdId();
        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-CHSC", "Household Share vs Close", null,
                receivedOn.minusDays(10), receivedOn.plusDays(10));
        fixtures.openCampaign(managerToken, campaignId);

        CountDownLatch tx1AcquiredShareLock = new CountDownLatch(1);
        CountDownLatch allowTx1Commit = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            try {
                Future<ContributionTarget> tx1 = pool.submit(() -> transactionTemplate.execute(status -> {
                    ContributionTarget target =
                            validator.validateForCollection(campaignId, householdId, receivedOn);
                    tx1AcquiredShareLock.countDown();
                    awaitLatch(allowTx1Commit, "Interrupted while holding FOR SHARE lock");
                    return target;
                }));

                assertTrue(tx1AcquiredShareLock.await(10, TimeUnit.SECONDS));

                String closePayload = mapper.writeValueAsString(Map.of("closedOn", receivedOn));
                Future<MvcResult> tx2Close = pool.submit(() -> mvc.perform(
                                post("/api/v1/households/{id}/close", householdId)
                                        .header("Authorization", "Bearer " + managerToken)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(closePayload))
                        .andReturn());

                Thread.sleep(300);
                assertFalse(tx2Close.isDone(),
                        "Household close (FOR UPDATE) must wait while collection validation holds FOR SHARE");

                allowTx1Commit.countDown();
                ContributionTarget validated = tx1.get(15, TimeUnit.SECONDS);
                MvcResult closeResult = tx2Close.get(15, TimeUnit.SECONDS);

                assertEquals(householdId, validated.householdId());
                assertNull(validated.householdClosedOn());
                assertEquals(200, closeResult.getResponse().getStatus());
                assertEquals("CLOSED", mapper.readTree(closeResult.getResponse().getContentAsString())
                        .path("status").asText());
            } finally {
                allowTx1Commit.countDown();
            }
        }

        ConflictException afterClose = assertThrows(ConflictException.class,
                () -> validateInTx(campaignId, householdId, receivedOn));
        assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, afterClose.getCode());
    }

    @Test
    void validateForCollectionWaitsForHouseholdCloseAndReadsLatestClosedOn() throws Exception {
        LocalDate receivedOn = fixtures.today();
        long headId = fixtures.createPerson(managerToken, "Head CloseFirst " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-HHCF", headId, receivedOn.minusDays(10)).householdId();
        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-CHCF", "Close First vs Validate", null,
                receivedOn.minusDays(10), receivedOn.plusDays(10));
        fixtures.openCampaign(managerToken, campaignId);

        CountDownLatch tx1LockedForUpdate = new CountDownLatch(1);
        CountDownLatch allowTx1Commit = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            try {
                Future<Void> tx1 = pool.submit(() -> {
                    transactionTemplate.executeWithoutResult(status -> {
                        Long lockedHouseholdId = jdbcTemplate.queryForObject(
                                SQL_LOCK_HOUSEHOLD_FOR_UPDATE, Long.class, householdId);
                        assertEquals(householdId, lockedHouseholdId);
                        int closedRows = jdbcTemplate.update(
                                SQL_CLOSE_HOUSEHOLD_FOR_TEST, receivedOn, managerAccountId, householdId);
                        assertEquals(1, closedRows);
                        int endedMemberships = jdbcTemplate.update(
                                SQL_END_OPEN_MEMBERSHIPS_FOR_TEST, receivedOn, managerAccountId, householdId);
                        assertEquals(1, endedMemberships);

                        tx1LockedForUpdate.countDown();
                        awaitLatch(allowTx1Commit, "Interrupted while holding FOR UPDATE lock");
                    });
                    return null;
                });

                assertTrue(tx1LockedForUpdate.await(10, TimeUnit.SECONDS));

                Future<ContributionTarget> tx2Validate = pool.submit(
                        () -> validateInTx(campaignId, householdId, receivedOn));

                Thread.sleep(300);
                assertFalse(tx2Validate.isDone(),
                        "validateForCollection (FOR SHARE) must wait while household close holds FOR UPDATE");

                allowTx1Commit.countDown();
                tx1.get(15, TimeUnit.SECONDS);

                ExecutionException failure = assertThrows(
                        ExecutionException.class,
                        () -> tx2Validate.get(15, TimeUnit.SECONDS));
                ConflictException conflict = assertInstanceOf(ConflictException.class, failure.getCause());
                assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, conflict.getCode());
            } finally {
                allowTx1Commit.countDown();
            }
        }
    }

    @Test
    void rejectsCallingValidateForCollectionOutsideActiveTransaction() throws Exception {
        LocalDate today = fixtures.today();
        long headId = fixtures.createPerson(managerToken, "Head NoTx " + fixtures.suffix());
        long householdId = fixtures.createHousehold(
                managerToken, prefix + "-HNOTX", headId, today.minusDays(5)).householdId();
        long campaignId = fixtures.createCampaign(
                managerToken, prefix + "-CNOTX", "Requires Enclosing Tx", null,
                today.minusDays(5), today.plusDays(5));
        fixtures.openCampaign(managerToken, campaignId);

        assertThrows(IllegalTransactionStateException.class,
                () -> validator.validateForCollection(campaignId, householdId, today));

        ContributionTarget insideTx = validateInTx(campaignId, householdId, today);
        assertEquals(campaignId, insideTx.campaignId());
        assertEquals(householdId, insideTx.householdId());
    }

    private ContributionTarget validateInTx(long campaignId, long householdId, LocalDate receivedOn) {
        return transactionTemplate.execute(
                status -> validator.validateForCollection(campaignId, householdId, receivedOn));
    }

    private static void awaitLatch(CountDownLatch latch, String interruptedMessage) {
        try {
            assertTrue(latch.await(15, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruptedMessage, ex);
        }
    }

    private static String loadSql(String classpathLocation) {
        try (var stream = new ClassPathResource(classpathLocation).getInputStream()) {
            return StreamUtils.copyToString(stream, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load SQL fixture: " + classpathLocation, ex);
        }
    }
}

package com.project.bluemoon.residency.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class HouseholdLookupMySqlIntegrationTest {

    @Autowired private HouseholdLookup householdLookup;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository changes;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private ResidencyLockRepository residencyLocks;

    private ResidencyTestFixtures fixtures;
    private long managerAccountId;
    private String token;
    private String codePrefix;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, changes, occupancies, occupancyChanges, residencyLocks);
        codePrefix = "BM16-" + fixtures.suffix().substring(0, 8);
        var manager = fixtures.createActiveAccount("MANAGER", "bm016");
        managerAccountId = manager.accountId();
        token = manager.token();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    @Test
    void evaluatesEligibilityAcrossCreationHeadTransferAndClosureWithoutOccupancy() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate startedOn = today.minusDays(30);
        LocalDate memberJoinedOn = today.minusDays(20);
        LocalDate transferDate = today.minusDays(10);
        LocalDate closedOn = today.minusDays(2);

        long firstHeadId = fixtures.createPerson(token, "BM-016 head 1 " + fixtures.suffix());
        String householdCode = code("LIFECYCLE");
        long householdId = createHousehold(householdCode, firstHeadId, startedOn);

        assertTrue(occupancies.findByHousehold_IdIn(List.of(householdId)).isEmpty());

        HouseholdEligibility withoutOccupancy = householdLookup.findEligibilityOn(householdId, today);
        assertEquals(new HouseholdEligibility(
                householdId,
                householdCode,
                HouseholdStatus.ACTIVE,
                startedOn,
                null,
                today,
                true), withoutOccupancy);

        long secondHeadId = fixtures.createPerson(token, "BM-016 head 2 " + fixtures.suffix());
        long secondMembershipId = addMember(householdId, secondHeadId, memberJoinedOn);

        MvcResult transferResult = mvc.perform(post("/api/v1/households/{id}/head-transfers", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new TransferHouseholdHeadRequest(
                                secondMembershipId, transferDate))))
                .andReturn();
        assertEquals(200, transferResult.getResponse().getStatus());

        HouseholdEligibility afterTransfer = householdLookup.findEligibilityOn(householdId, transferDate);
        assertEquals(new HouseholdEligibility(
                householdId,
                householdCode,
                HouseholdStatus.ACTIVE,
                startedOn,
                null,
                transferDate,
                true), afterTransfer);

        MvcResult closeResult = mvc.perform(post("/api/v1/households/{id}/close", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CloseHouseholdRequest(closedOn))))
                .andReturn();
        assertEquals(200, closeResult.getResponse().getStatus());

        assertEligibility(householdId, householdCode, HouseholdStatus.CLOSED,
                startedOn, closedOn, startedOn.minusDays(1), false);
        assertEligibility(householdId, householdCode, HouseholdStatus.CLOSED,
                startedOn, closedOn, startedOn, true);
        assertEligibility(householdId, householdCode, HouseholdStatus.CLOSED,
                startedOn, closedOn, closedOn.minusDays(1), true);
        assertEligibility(householdId, householdCode, HouseholdStatus.CLOSED,
                startedOn, closedOn, closedOn, false);
        assertEligibility(householdId, householdCode, HouseholdStatus.CLOSED,
                startedOn, closedOn, closedOn.plusDays(1), false);
    }

    @Test
    void treatsFutureStartHouseholdAsIneligibleBeforeValidFrom() throws Exception {
        LocalDate today = fixtures.today();
        LocalDate futureStart = today.plusDays(10);
        long futureHeadId = fixtures.createPerson(token, "BM-016 future head " + fixtures.suffix());
        String householdCode = code("FUTURE");
        long householdId = createHousehold(householdCode, futureHeadId, futureStart);

        HouseholdEligibility onToday = householdLookup.findEligibilityOn(householdId, today);
        assertFalse(onToday.eligible());
        assertEquals(futureStart, onToday.startedOn());
        assertNull(onToday.closedOn());
        assertEquals(HouseholdStatus.ACTIVE, onToday.status());
        assertEquals(today, onToday.effectiveOn());

        assertFalse(householdLookup.findEligibilityOn(householdId, futureStart.minusDays(1)).eligible());

        HouseholdEligibility onFutureStart = householdLookup.findEligibilityOn(householdId, futureStart);
        assertEquals(new HouseholdEligibility(
                householdId,
                householdCode,
                HouseholdStatus.ACTIVE,
                futureStart,
                null,
                futureStart,
                true), onFutureStart);
    }

    @Test
    void throwsNotFoundWhenHouseholdDoesNotExistAndInvalidDateWhenNull() {
        long missingHouseholdId = Long.MAX_VALUE;

        assertThrows(
                ResourceNotFoundException.class,
                () -> householdLookup.findEligibilityOn(missingHouseholdId, fixtures.today()));

        BusinessException invalidDate = assertThrows(
                BusinessException.class,
                () -> householdLookup.findEligibilityOn(missingHouseholdId, null));
        assertEquals("INVALID_EFFECTIVE_DATE", invalidDate.getCode());
    }

    @Test
    void findEligibilityOnForShareSerializesConcurrentHouseholdCloseOnMySql() throws Exception {
        LocalDate receivedOn = fixtures.today();
        LocalDate startedOn = receivedOn.minusDays(10);
        long headPersonId = fixtures.createPerson(token, "BM-016 share close head " + fixtures.suffix());
        String householdCode = code("SHARE-CLOSE");
        long householdId = createHousehold(householdCode, headPersonId, startedOn);

        CountDownLatch tx1AcquiredShareLock = new CountDownLatch(1);
        CountDownLatch allowTx1Commit = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            try {
                Future<HouseholdEligibility> tx1 = pool.submit(() -> transactionTemplate.execute(status -> {
                    HouseholdEligibility eligibility =
                            householdLookup.findEligibilityOnForShare(householdId, receivedOn);
                    tx1AcquiredShareLock.countDown();
                    awaitLatch(allowTx1Commit, "Interrupted while holding FOR SHARE lock");
                    return eligibility;
                }));

                assertTrue(tx1AcquiredShareLock.await(10, TimeUnit.SECONDS));

                String closePayload = mapper.writeValueAsString(new CloseHouseholdRequest(receivedOn));
                Future<MvcResult> tx2Close = pool.submit(() -> mvc.perform(
                                post("/api/v1/households/{id}/close", householdId)
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(closePayload))
                        .andReturn());

                Thread.sleep(300);
                assertFalse(tx2Close.isDone(),
                        "POST /close (FOR UPDATE) must wait while findEligibilityOnForShare holds FOR SHARE");

                allowTx1Commit.countDown();
                HouseholdEligibility tx1Result = tx1.get(15, TimeUnit.SECONDS);
                MvcResult closeResult = tx2Close.get(15, TimeUnit.SECONDS);

                assertEquals(new HouseholdEligibility(
                        householdId,
                        householdCode,
                        HouseholdStatus.ACTIVE,
                        startedOn,
                        null,
                        receivedOn,
                        true), tx1Result);
                assertEquals(200, closeResult.getResponse().getStatus());
            } finally {
                allowTx1Commit.countDown();
            }
        }

        HouseholdEligibility afterClose = findEligibilityForShareInTx(householdId, receivedOn);
        assertEquals(new HouseholdEligibility(
                householdId,
                householdCode,
                HouseholdStatus.CLOSED,
                startedOn,
                receivedOn,
                receivedOn,
                false), afterClose);
    }

    @Test
    void findEligibilityOnForShareWaitsForExclusiveCloseAndReadsCommittedClosedOn() throws Exception {
        LocalDate receivedOn = fixtures.today();
        LocalDate startedOn = receivedOn.minusDays(10);
        long headPersonId = fixtures.createPerson(token, "BM-016 close first head " + fixtures.suffix());
        String householdCode = code("CLOSE-SHARE");
        long householdId = createHousehold(householdCode, headPersonId, startedOn);

        CountDownLatch tx1AcquiredExclusiveLock = new CountDownLatch(1);
        CountDownLatch allowTx1Commit = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            try {
                Future<Void> tx1 = pool.submit(() -> {
                    transactionTemplate.executeWithoutResult(status -> {
                        Household household = households.findByIdForUpdate(householdId).orElseThrow();
                        household.close(receivedOn, managerAccountId, clock.instant());
                        households.flush();
                        tx1AcquiredExclusiveLock.countDown();
                        awaitLatch(allowTx1Commit, "Interrupted while holding FOR UPDATE lock");
                    });
                    return null;
                });

                assertTrue(tx1AcquiredExclusiveLock.await(10, TimeUnit.SECONDS));

                Future<HouseholdEligibility> tx2Lookup = pool.submit(
                        () -> findEligibilityForShareInTx(householdId, receivedOn));

                Thread.sleep(300);
                assertFalse(tx2Lookup.isDone(),
                        "findEligibilityOnForShare (FOR SHARE) must wait while close transaction holds FOR UPDATE");

                allowTx1Commit.countDown();
                tx1.get(15, TimeUnit.SECONDS);
                HouseholdEligibility afterClose = tx2Lookup.get(15, TimeUnit.SECONDS);

                assertEquals(new HouseholdEligibility(
                        householdId,
                        householdCode,
                        HouseholdStatus.CLOSED,
                        startedOn,
                        receivedOn,
                        receivedOn,
                        false), afterClose);
            } finally {
                allowTx1Commit.countDown();
            }
        }
    }

    @Test
    void rejectsFindEligibilityOnForShareOutsideActiveTransaction() throws Exception {
        LocalDate today = fixtures.today();
        long headPersonId = fixtures.createPerson(token, "BM-016 no tx head " + fixtures.suffix());
        long householdId = createHousehold(code("NOTX"), headPersonId, today.minusDays(5));

        assertTrue(householdLookup.findEligibilityOn(householdId, today).eligible());
        assertThrows(IllegalTransactionStateException.class,
                () -> householdLookup.findEligibilityOnForShare(householdId, today));
    }

    private HouseholdEligibility findEligibilityForShareInTx(long householdId, LocalDate effectiveOn) {
        return transactionTemplate.execute(
                status -> householdLookup.findEligibilityOnForShare(householdId, effectiveOn));
    }

    private static void awaitLatch(CountDownLatch latch, String interruptedMessage) {
        try {
            assertTrue(latch.await(15, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruptedMessage, ex);
        }
    }

    private void assertEligibility(
            long householdId,
            String householdCode,
            HouseholdStatus expectedStatus,
            LocalDate expectedStartedOn,
            LocalDate expectedClosedOn,
            LocalDate effectiveOn,
            boolean expectedEligible) {
        HouseholdEligibility result = householdLookup.findEligibilityOn(householdId, effectiveOn);
        assertEquals(new HouseholdEligibility(
                householdId,
                householdCode,
                expectedStatus,
                expectedStartedOn,
                expectedClosedOn,
                effectiveOn,
                expectedEligible), result);
    }

    private long createHousehold(String householdCode, long headPersonId, LocalDate validFrom)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                householdCode, headPersonId, validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus());
        long householdId = mapper.readTree(result.getResponse().getContentAsString())
                .path("householdId").asLong();
        fixtures.trackHousehold(householdId);
        return householdId;
    }

    private long addMember(long householdId, long personId, LocalDate validFrom) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(
                                personId, validFrom))))
                .andReturn();
        assertEquals(201, result.getResponse().getStatus());
        return mapper.readTree(result.getResponse().getContentAsString())
                .path("membershipId").asLong();
    }

    private String code(String suffix) {
        return codePrefix + "-" + suffix;
    }
}

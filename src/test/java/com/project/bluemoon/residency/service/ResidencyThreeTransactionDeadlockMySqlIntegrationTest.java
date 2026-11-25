package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.ResidencyLockId;
import com.project.bluemoon.residency.entity.ResidencyLockType;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import java.sql.SQLException;
import java.sql.SQLTransactionRollbackException;
import java.sql.SQLTransientConnectionException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class ResidencyThreeTransactionDeadlockMySqlIntegrationTest {

    private static final String TX1_THREAD = "dl-tx1";
    private static final String TX2_THREAD = "dl-tx2";
    private static final String TX3_THREAD = "dl-tx3";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Clock clock;
    @Autowired private HouseholdRepository households;
    @Autowired private HouseholdMembershipRepository memberships;
    @Autowired private HouseholdChangeRepository householdChanges;
    @Autowired private HouseholdOccupancyRepository occupancies;
    @Autowired private HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired private ResidencyLockRepository residencyLocks;

    @MockitoSpyBean private ResidencyLockCoordinator lockCoordinator;

    private ResidencyTestFixtures fixtures;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "dl3").token();
    }

    @AfterEach
    void tearDown() {
        reset(lockCoordinator);
        fixtures.cleanup();
    }

    @Test
    void threeConcurrentTransactionsOnMissingLockRowSurviveTx1RollbackWithOneSuccessAndOneOverlap()
            throws Exception {
        String dupCode = "DL-DUP-" + fixtures.suffix().substring(0, 6);
        long head0 = fixtures.createPerson(token, "Head Zero");
        createHousehold(dupCode, head0);
        long h1 = createHousehold("DL-H1-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Head One"));
        long h2 = createHousehold("DL-H2-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Head Two"));

        long targetPersonId = fixtures.createPerson(token, "Three Way Contender");
        assertFalse(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.PERSON, targetPersonId)));

        CountDownLatch tx1InsertedLockRow = new CountDownLatch(1);
        CountDownLatch waitersEnteredLock = new CountDownLatch(2);
        CountDownLatch allowTx1Rollback = new CountDownLatch(1);
        AtomicBoolean tx1PausedOnce = new AtomicBoolean();
        AtomicBoolean tx2EnteredOnce = new AtomicBoolean();
        AtomicBoolean tx3EnteredOnce = new AtomicBoolean();
        AtomicInteger lockCalls = new AtomicInteger();

        doAnswer(inv -> {
            lockCalls.incrementAndGet();
            String threadName = Thread.currentThread().getName();
            if (TX1_THREAD.equals(threadName) && tx1PausedOnce.compareAndSet(false, true)) {
                Object res = inv.callRealMethod();
                tx1InsertedLockRow.countDown();
                assertTrue(allowTx1Rollback.await(15, TimeUnit.SECONDS));
                return res;
            }
            if (TX2_THREAD.equals(threadName) && tx2EnteredOnce.compareAndSet(false, true)) {
                waitersEnteredLock.countDown();
            } else if (TX3_THREAD.equals(threadName) && tx3EnteredOnce.compareAndSet(false, true)) {
                waitersEnteredLock.countDown();
            }
            return inv.callRealMethod();
        }).when(lockCoordinator).lockPerson(targetPersonId);

        try (ExecutorService pool = Executors.newFixedThreadPool(3)) {
            // Tx1 inserts uncommitted ('PERSON', targetPersonId), pauses, then fails on duplicate code and rolls back.
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> createHouseholdRaw(dupCode, targetPersonId)));
            assertTrue(tx1InsertedLockRow.await(10, TimeUnit.SECONDS));

            // Tx2 and Tx3 both try to add targetPersonId to different households while Tx1 holds the new lock row.
            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> addMember(h1, targetPersonId, LocalDate.of(2025, 2, 1))));
            Future<MvcResult> tx3 = pool.submit(() -> runNamed(TX3_THREAD,
                    () -> addMember(h2, targetPersonId, LocalDate.of(2025, 3, 1))));

            assertTrue(waitersEnteredLock.await(10, TimeUnit.SECONDS));
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must be blocked in MySQL waiting on Tx1's new lock row");
            assertFalse(tx3.isDone(), "Tx3 must be blocked in MySQL waiting on Tx1's new lock row");

            allowTx1Rollback.countDown();

            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);
            MvcResult r3 = tx3.get(15, TimeUnit.SECONDS);

            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("HOUSEHOLD_CODE_EXISTS", json(r1).path("errorCode").asText());

            int s2 = r2.getResponse().getStatus();
            int s3 = r3.getResponse().getStatus();
            assertEquals(Set.of(201, 409), Set.of(s2, s3),
                    "Expected one 201 and one 409, got statuses " + s2 + " (" + r2.getResponse().getContentAsString()
                            + ") and " + s3 + " (" + r3.getResponse().getContentAsString() + ")");

            MvcResult conflict = s2 == 409 ? r2 : r3;
            JsonNode conflictJson = json(conflict);
            assertEquals("DUPLICATE_RESOURCE", conflictJson.path("code").asText());
            assertEquals("PERSON_MEMBERSHIP_OVERLAP", conflictJson.path("errorCode").asText());

            MvcResult winner = s2 == 201 ? r2 : r3;
            long winnerHouseholdId = s2 == 201 ? h1 : h2;

            List<HouseholdMembership> finalMemberships = memberships.findByHousehold_IdIn(List.of(h1, h2)).stream()
                    .filter(m -> Long.valueOf(targetPersonId).equals(m.getPersonId()))
                    .toList();
            assertEquals(1, finalMemberships.size());
            assertEquals(winnerHouseholdId, finalMemberships.getFirst().getHousehold().getId());
            assertEquals(
                    json(winner).path("membershipId").asLong(),
                    finalMemberships.getFirst().getId());
            assertEquals(0, householdChanges.findByHousehold_IdIn(List.of(h1, h2)).size());
            assertTrue(lockCalls.get() >= 4,
                    "Expected deadlock victim to retry lockPerson at least once, actual calls=" + lockCalls.get());
        }
    }

    @Test
    void threeConcurrentTransactionsOnMissingUnitLockRowSurviveTx1RollbackWithOneSuccessAndOneOverlap()
            throws Exception {
        long h0 = createHousehold("DL-U0-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Unit Head Zero"));
        long existingUnit = fixtures.createUnit(token, "DLU0-" + fixtures.suffix().substring(0, 6),
                UnitType.APARTMENT, true);
        assertEquals(201, moveIn(h0, existingUnit, LocalDate.of(2025, 1, 1)).getResponse().getStatus());

        long h1 = createHousehold("DL-U1-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Unit Head One"));
        long h2 = createHousehold("DL-U2-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Unit Head Two"));
        long targetUnitId = fixtures.createUnit(token, "DLUT-" + fixtures.suffix().substring(0, 6),
                UnitType.APARTMENT, true);
        assertFalse(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.UNIT, targetUnitId)));

        CountDownLatch tx1InsertedLockRow = new CountDownLatch(1);
        CountDownLatch waitersEnteredLock = new CountDownLatch(2);
        CountDownLatch allowTx1Rollback = new CountDownLatch(1);
        AtomicBoolean tx1PausedOnce = new AtomicBoolean();
        AtomicBoolean tx2EnteredOnce = new AtomicBoolean();
        AtomicBoolean tx3EnteredOnce = new AtomicBoolean();
        AtomicInteger lockCalls = new AtomicInteger();

        doAnswer(inv -> {
            lockCalls.incrementAndGet();
            String threadName = Thread.currentThread().getName();
            if (TX1_THREAD.equals(threadName) && tx1PausedOnce.compareAndSet(false, true)) {
                Object res = inv.callRealMethod();
                tx1InsertedLockRow.countDown();
                assertTrue(allowTx1Rollback.await(15, TimeUnit.SECONDS));
                return res;
            }
            if (TX2_THREAD.equals(threadName) && tx2EnteredOnce.compareAndSet(false, true)) {
                waitersEnteredLock.countDown();
            } else if (TX3_THREAD.equals(threadName) && tx3EnteredOnce.compareAndSet(false, true)) {
                waitersEnteredLock.countDown();
            }
            return inv.callRealMethod();
        }).when(lockCoordinator).lockUnit(targetUnitId);

        try (ExecutorService pool = Executors.newFixedThreadPool(3)) {
            // Tx1 locks targetUnitId, pauses, then fails HOUSEHOLD_OCCUPANCY_OVERLAP on h0 and rolls back.
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> moveIn(h0, targetUnitId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1InsertedLockRow.await(10, TimeUnit.SECONDS));

            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> moveIn(h1, targetUnitId, LocalDate.of(2025, 2, 1))));
            Future<MvcResult> tx3 = pool.submit(() -> runNamed(TX3_THREAD,
                    () -> moveIn(h2, targetUnitId, LocalDate.of(2025, 3, 1))));

            assertTrue(waitersEnteredLock.await(10, TimeUnit.SECONDS));
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must block on Tx1's new UNIT lock row");
            assertFalse(tx3.isDone(), "Tx3 must block on Tx1's new UNIT lock row");

            allowTx1Rollback.countDown();

            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);
            MvcResult r3 = tx3.get(15, TimeUnit.SECONDS);

            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("HOUSEHOLD_OCCUPANCY_OVERLAP", json(r1).path("errorCode").asText());

            int s2 = r2.getResponse().getStatus();
            int s3 = r3.getResponse().getStatus();
            assertEquals(Set.of(201, 409), Set.of(s2, s3),
                    "Expected one 201 and one 409, got " + s2 + " and " + s3);

            MvcResult conflict = s2 == 409 ? r2 : r3;
            assertEquals("DUPLICATE_RESOURCE", json(conflict).path("code").asText());
            assertEquals("UNIT_OCCUPANCY_OVERLAP", json(conflict).path("errorCode").asText());

            long winnerHouseholdId = s2 == 201 ? h1 : h2;
            List<HouseholdOccupancy> finalOccupancies = occupancies.findByHousehold_IdIn(List.of(h1, h2)).stream()
                    .filter(o -> Long.valueOf(targetUnitId).equals(o.getUnitId()))
                    .toList();
            assertEquals(1, finalOccupancies.size());
            assertEquals(winnerHouseholdId, finalOccupancies.getFirst().getHousehold().getId());
            assertEquals(1, occupancyChanges.findByHousehold_IdIn(List.of(h1, h2)).size());
            assertTrue(lockCalls.get() >= 4,
                    "Expected deadlock victim to retry lockUnit at least once, actual calls=" + lockCalls.get());
        }
    }

    @Test
    void stopsAtRetryLimitOnPersistent1213AndDoesNotRetryNonDeadlockErrorsOverHttp() throws Exception {
        long h1 = createHousehold("DL-LIM-" + fixtures.suffix().substring(0, 6),
                fixtures.createPerson(token, "Limit Head"));
        long person1 = fixtures.createPerson(token, "Exhaust Retry Person");
        long person2 = fixtures.createPerson(token, "Lock Wait Timeout Person");
        long person3 = fixtures.createPerson(token, "Connection Failure Person");

        AtomicInteger deadlockAttempts = new AtomicInteger();
        doAnswer(inv -> {
            deadlockAttempts.incrementAndGet();
            throw new CannotAcquireLockException("Deadlock",
                    new SQLTransactionRollbackException(
                            "Deadlock found when trying to get lock; try restarting transaction", "40001", 1213));
        }).when(lockCoordinator).lockPerson(person1);

        MvcResult exhausted = addMember(h1, person1, LocalDate.of(2025, 2, 1));
        assertEquals(500, exhausted.getResponse().getStatus());
        String exhaustedBody = exhausted.getResponse().getContentAsString();
        assertEquals("Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau",
                json(exhausted).path("detail").asText());
        assertFalse(exhaustedBody.contains("residency_lock"));
        assertFalse(exhaustedBody.contains("1213"));
        assertFalse(exhaustedBody.contains("Deadlock found"));
        assertEquals(ResidencyDeadlockRetryExecutor.MAX_ATTEMPTS, deadlockAttempts.get());

        AtomicInteger timeoutAttempts = new AtomicInteger();
        doAnswer(inv -> {
            timeoutAttempts.incrementAndGet();
            throw new CannotAcquireLockException("Timeout",
                    new SQLException("Lock wait timeout exceeded; try restarting transaction", "HY000", 1205));
        }).when(lockCoordinator).lockPerson(person2);

        MvcResult timedOut = addMember(h1, person2, LocalDate.of(2025, 2, 1));
        assertEquals(500, timedOut.getResponse().getStatus());
        assertEquals(1, timeoutAttempts.get());

        AtomicInteger connFailureAttempts = new AtomicInteger();
        doAnswer(inv -> {
            connFailureAttempts.incrementAndGet();
            throw new CannotAcquireLockException("Conn lost",
                    new SQLTransientConnectionException("Communications link failure", "08S01", 0));
        }).when(lockCoordinator).lockPerson(person3);

        MvcResult connFailed = addMember(h1, person3, LocalDate.of(2025, 2, 1));
        assertEquals(500, connFailed.getResponse().getStatus());
        assertEquals(1, connFailureAttempts.get());

        assertTrue(memberships.findByHousehold_IdIn(List.of(h1)).stream()
                .noneMatch(m -> Set.of(person1, person2, person3).contains(m.getPersonId())));
    }

    private long createHousehold(String code, long headPersonId) throws Exception {
        MvcResult result = createHouseholdRaw(code, headPersonId);
        assertEquals(201, result.getResponse().getStatus());
        return json(result).path("householdId").asLong();
    }

    private MvcResult createHouseholdRaw(String code, long headPersonId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                code, headPersonId, LocalDate.of(2025, 1, 1)))))
                .andReturn();
        if (result.getResponse().getStatus() == 201) {
            fixtures.trackHousehold(json(result).path("householdId").asLong());
        }
        return result;
    }

    private MvcResult addMember(long householdId, long personId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(personId, validFrom))))
                .andReturn();
    }

    private MvcResult moveIn(long householdId, long unitId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(unitId, validFrom))))
                .andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    private static <T> T runNamed(String name, ThrowingSupplier<T> action) throws Exception {
        Thread current = Thread.currentThread();
        String previous = current.getName();
        current.setName(name);
        try {
            return action.get();
        } finally {
            current.setName(previous);
        }
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}

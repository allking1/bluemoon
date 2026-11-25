package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.entity.ResidencyLockId;
import com.project.bluemoon.residency.entity.ResidencyLockType;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=1000"
})
@AutoConfigureMockMvc
class ResidencyLockLimitedPoolMySqlIntegrationTest {

    private static final String TX1_THREAD = "pool-tx1";
    private static final String TX2_THREAD = "pool-tx2";

    @Autowired private DataSource dataSource;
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
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertEquals(2, hikari.getMaximumPoolSize());
        assertEquals(1000L, hikari.getConnectionTimeout());

        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "limpool").token();
    }

    @AfterEach
    void tearDown() {
        reset(lockCoordinator);
        fixtures.cleanup();
    }

    @Test
    void mysqlUpsertLockHoldsUntilRollbackAndCommitForBothNewAndExistingRows() throws Exception {
        long personId = fixtures.createPerson(token, "Lock Target Person");
        ResidencyLockId personLockId = new ResidencyLockId(ResidencyLockType.PERSON, personId);
        assertFalse(residencyLocks.existsById(personLockId));

        // 1. Standalone rollback on a new row removes the uncommitted lock row.
        transactionTemplate.executeWithoutResult(status -> {
            lockCoordinator.lockPerson(personId);
            status.setRollbackOnly();
        });
        assertFalse(residencyLocks.existsById(personLockId));

        // 2. New row: Tx1 acquires lock and rolls back -> Tx2 unblocks, inserts row, and commits.
        CountDownLatch tx1LockedNew = new CountDownLatch(1);
        CountDownLatch releaseTx1Rollback = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Void> tx1 = pool.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> {
                    lockCoordinator.lockPerson(personId);
                    tx1LockedNew.countDown();
                    awaitLatch(releaseTx1Rollback);
                    status.setRollbackOnly();
                });
                return null;
            });
            assertTrue(tx1LockedNew.await(10, TimeUnit.SECONDS));

            Future<Void> tx2 = pool.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> lockCoordinator.lockPerson(personId));
                return null;
            });
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must block until Tx1 rolls back new lock row");

            releaseTx1Rollback.countDown();
            tx1.get(15, TimeUnit.SECONDS);
            tx2.get(15, TimeUnit.SECONDS);
        }
        assertTrue(residencyLocks.existsById(personLockId));

        // 3. Existing row: Tx1 acquires X-lock -> Tx2 blocks -> Tx1 commits -> Tx2 completes.
        CountDownLatch tx1LockedExisting = new CountDownLatch(1);
        CountDownLatch releaseTx1Commit = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Void> tx1 = pool.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> {
                    lockCoordinator.lockPerson(personId);
                    tx1LockedExisting.countDown();
                    awaitLatch(releaseTx1Commit);
                });
                return null;
            });
            assertTrue(tx1LockedExisting.await(10, TimeUnit.SECONDS));

            Future<Void> tx2 = pool.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> lockCoordinator.lockPerson(personId));
                return null;
            });
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must block on existing ResidencyLock row until Tx1 commits");

            releaseTx1Commit.countDown();
            tx1.get(15, TimeUnit.SECONDS);
            tx2.get(15, TimeUnit.SECONDS);
        }
    }

    @Test
    void concurrentDisjointWritesCompleteWithoutPoolExhaustionOnTwoConnectionPool() throws Exception {
        long personA = fixtures.createPerson(token, "Pool Valid A");
        long personB = fixtures.createPerson(token, "Pool Valid B");
        CountDownLatch bothAcquired = new CountDownLatch(2);

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            bothAcquired.countDown();
            assertTrue(bothAcquired.await(5, TimeUnit.SECONDS),
                    "Both transactions must hold a lock simultaneously without needing a 3rd connection");
            return res;
        }).when(lockCoordinator).lockPerson(org.mockito.ArgumentMatchers.anyLong());

        String suffix6 = fixtures.suffix().substring(0, 6);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> f1 = pool.submit(() -> createHouseholdRaw("LP-A-" + suffix6, personA));
            Future<MvcResult> f2 = pool.submit(() -> createHouseholdRaw("LP-B-" + suffix6, personB));

            MvcResult r1 = f1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = f2.get(15, TimeUnit.SECONDS);

            assertEquals(201, r1.getResponse().getStatus());
            assertEquals(201, r2.getResponse().getStatus());
        }
    }

    @Test
    void concurrentOverlappingWritesSerializeAndRejectConflictOnTwoConnectionPool() throws Exception {
        long h1 = createHousehold("LP-OV1");
        long h2 = createHousehold("LP-OV2");
        long sharedPersonId = fixtures.createPerson(token, "Shared Overlap Person");
        long sharedUnitId = fixtures.createUnit(token, "LPU-" + fixtures.suffix().substring(0, 7),
                UnitType.APARTMENT, true);

        // Pre-seed UNIT lock row via a committed move-in + leave so unit contention hits an EXISTING lock row,
        // while sharedPersonId hits a NEW lock row.
        MvcResult seedMove = moveIn(h1, sharedUnitId, LocalDate.of(2024, 1, 1));
        assertEquals(201, seedMove.getResponse().getStatus());
        long seedOccId = mapper.readTree(seedMove.getResponse().getContentAsString()).path("occupancyId").asLong();
        assertEquals(200, mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", h1, seedOccId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(LocalDate.of(2024, 6, 1)))))
                .andReturn().getResponse().getStatus());
        assertTrue(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.UNIT, sharedUnitId)));
        assertFalse(residencyLocks.existsById(new ResidencyLockId(ResidencyLockType.PERSON, sharedPersonId)));

        // A. Concurrent addMember for same Person (NEW lock row) under poolSize=2.
        CountDownLatch tx1LockedPerson = new CountDownLatch(1);
        CountDownLatch allowTx1Person = new CountDownLatch(1);
        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1LockedPerson.countDown();
                awaitLatch(allowTx1Person);
            }
            return res;
        }).when(lockCoordinator).lockPerson(sharedPersonId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> addMember(h1, sharedPersonId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1LockedPerson.await(10, TimeUnit.SECONDS));

            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> addMember(h2, sharedPersonId, LocalDate.of(2025, 3, 1))));
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must serialize on new PERSON lock row");

            allowTx1Person.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);

            assertEquals(201, r1.getResponse().getStatus());
            assertEquals(409, r2.getResponse().getStatus());
            assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(r2));
        }

        // B. Concurrent moveIn for same Unit (EXISTING lock row) under poolSize=2.
        CountDownLatch tx1LockedUnit = new CountDownLatch(1);
        CountDownLatch allowTx1Unit = new CountDownLatch(1);
        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1LockedUnit.countDown();
                awaitLatch(allowTx1Unit);
            }
            return res;
        }).when(lockCoordinator).lockUnit(sharedUnitId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> moveIn(h1, sharedUnitId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1LockedUnit.await(10, TimeUnit.SECONDS));

            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> moveIn(h2, sharedUnitId, LocalDate.of(2025, 4, 1))));
            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must serialize on existing UNIT lock row");

            allowTx1Unit.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);

            assertEquals(201, r1.getResponse().getStatus());
            assertEquals(409, r2.getResponse().getStatus());
            assertEquals("UNIT_OCCUPANCY_OVERLAP", errorCode(r2));
        }

        assertEquals(List.of(h1), memberships.findAll().stream()
                .filter(m -> Long.valueOf(sharedPersonId).equals(m.getPersonId()))
                .map(m -> m.getHousehold().getId())
                .toList());
    }

    private long createHousehold(String prefix) throws Exception {
        long headId = fixtures.createPerson(token, "Head " + prefix);
        MvcResult result = createHouseholdRaw(prefix + "-" + fixtures.suffix().substring(0, 6), headId);
        assertEquals(201, result.getResponse().getStatus());
        return mapper.readTree(result.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private MvcResult createHouseholdRaw(String code, long headPersonId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new CreateHouseholdRequest(
                                code, headPersonId, LocalDate.of(2024, 1, 1)))))
                .andReturn();
        if (result.getResponse().getStatus() == 201) {
            fixtures.trackHousehold(mapper.readTree(result.getResponse().getContentAsString())
                    .path("householdId").asLong());
        }
        return result;
    }

    private MvcResult addMember(long householdId, long personId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new AddHouseholdMemberRequest(personId, validFrom))))
                .andReturn();
    }

    private MvcResult moveIn(long householdId, long unitId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(unitId, validFrom))))
                .andReturn();
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertTrue(latch.await(15, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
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

    private String errorCode(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString()).path("errorCode").asText();
    }

    private String bearer() {
        return "Bearer " + token;
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}

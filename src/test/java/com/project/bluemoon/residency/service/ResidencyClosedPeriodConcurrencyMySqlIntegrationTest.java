package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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

@SpringBootTest
@AutoConfigureMockMvc
class ResidencyClosedPeriodConcurrencyMySqlIntegrationTest {

    private static final String TX1_THREAD = "residency-tx1";
    private static final String TX2_THREAD = "residency-tx2";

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

    @MockitoSpyBean private PersonDirectory personDirectory;
    @MockitoSpyBean private UnitLookup unitLookup;
    @MockitoSpyBean private ResidencyLockCoordinator lockCoordinator;

    private ResidencyTestFixtures fixtures;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        fixtures = new ResidencyTestFixtures(
                mvc, mapper, jdbcTemplate, passwordEncoder, transactionTemplate, clock,
                households, memberships, householdChanges, occupancies, occupancyChanges, residencyLocks);
        token = fixtures.createActiveAccount("MANAGER", "conc").token();
    }

    @AfterEach
    void tearDown() {
        reset(personDirectory, unitLookup, lockCoordinator);
        fixtures.cleanup();
    }

    @Test
    void addMemberSerializesAndBlocksClosedOverlapByOtherHousehold() throws Exception {
        long h1 = createHousehold("CONC-M1A", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-M1B", LocalDate.of(2020, 1, 1));
        long personId = fixtures.createPerson(token, "Concurrent Person A");

        CountDownLatch tx1AcquiredLock = new CountDownLatch(1);
        CountDownLatch allowTx1Proceed = new CountDownLatch(1);

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1AcquiredLock.countDown();
                assertTrue(allowTx1Proceed.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(lockCoordinator).lockPerson(personId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> addMember(h1, personId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1AcquiredLock.await(10, TimeUnit.SECONDS));

            // Tx2 attempts to create and close an overlapping membership on another household while Tx1 is mid-flight.
            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD, () -> {
                MvcResult added = addMember(h2, personId, LocalDate.of(2025, 6, 1));
                if (added.getResponse().getStatus() == 201) {
                    long m2 = mapper.readTree(added.getResponse().getContentAsString())
                            .path("membershipId").asLong();
                    leaveMember(h2, m2, LocalDate.of(2025, 12, 1));
                }
                return added;
            }));

            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must block on ResidencyLock for the same Person");

            allowTx1Proceed.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);

            assertEquals(201, r1.getResponse().getStatus());
            assertEquals(409, r2.getResponse().getStatus());
            assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(r2));
        }

        List<HouseholdMembership> all = membershipsForPerson(personId);
        assertEquals(1, all.size());
        assertEquals(h1, all.getFirst().getHousehold().getId());
    }

    @Test
    void addMemberRejectsClosedOverlapCommittedAfterTx1SnapshotStarted() throws Exception {
        long h1 = createHousehold("CONC-M2A", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-M2B", LocalDate.of(2020, 1, 1));
        long personId = fixtures.createPerson(token, "Concurrent Person B");

        CountDownLatch tx1SnapshotOpened = new CountDownLatch(1);
        CountDownLatch tx2CommittedClosedPeriod = new CountDownLatch(1);

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1SnapshotOpened.countDown();
                assertTrue(tx2CommittedClosedPeriod.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(personDirectory).requireExists(personId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> addMember(h1, personId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1SnapshotOpened.await(10, TimeUnit.SECONDS));

            // Tx2 creates AND closes [2025-06-01, 2025-12-01) and commits before Tx1 locks Person.
            MvcResult tx2Add = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> addMember(h2, personId, LocalDate.of(2025, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Add.getResponse().getStatus());
            long m2 = mapper.readTree(tx2Add.getResponse().getContentAsString())
                    .path("membershipId").asLong();
            MvcResult tx2Leave = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveMember(h2, m2, LocalDate.of(2025, 12, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(200, tx2Leave.getResponse().getStatus());

            tx2CommittedClosedPeriod.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(r1));
        }

        List<HouseholdMembership> all = membershipsForPerson(personId);
        assertEquals(1, all.size());
        assertEquals(h2, all.getFirst().getHousehold().getId());
        assertEquals(LocalDate.of(2025, 12, 1), all.getFirst().getValidTo());
    }

    @Test
    void createHouseholdRejectsClosedOverlapCommittedAfterTx1SnapshotStarted() throws Exception {
        long h2 = createHousehold("CONC-CR2", LocalDate.of(2020, 1, 1));
        long personId = fixtures.createPerson(token, "Concurrent Head");

        CountDownLatch tx1SnapshotOpened = new CountDownLatch(1);
        CountDownLatch tx2CommittedClosedPeriod = new CountDownLatch(1);

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1SnapshotOpened.countDown();
                assertTrue(tx2CommittedClosedPeriod.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(personDirectory).requireExists(personId);

        String code1 = "CONC-CR1-" + fixtures.suffix().substring(0, 6);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> createHouseholdRaw(code1, personId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1SnapshotOpened.await(10, TimeUnit.SECONDS));

            MvcResult tx2Add = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> addMember(h2, personId, LocalDate.of(2025, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Add.getResponse().getStatus());
            long m2 = mapper.readTree(tx2Add.getResponse().getContentAsString())
                    .path("membershipId").asLong();
            assertEquals(200, pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveMember(h2, m2, LocalDate.of(2025, 12, 1))))
                    .get(15, TimeUnit.SECONDS).getResponse().getStatus());

            tx2CommittedClosedPeriod.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("PERSON_MEMBERSHIP_OVERLAP", errorCode(r1));
        }

        assertFalse(households.existsByCodeIgnoreCase(code1));
        List<HouseholdMembership> all = membershipsForPerson(personId);
        assertEquals(1, all.size());
        assertEquals(LocalDate.of(2025, 12, 1), all.getFirst().getValidTo());
    }

    @Test
    void cancelLeaveRejectsClosedOverlapCommittedAfterTx1SnapshotStarted() throws Exception {
        long h1 = createHousehold("CONC-CL1", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-CL2", LocalDate.of(2020, 1, 1));
        long personId = fixtures.createPerson(token, "Concurrent Leave Canceller");
        MvcResult m1Res = addMember(h1, personId, LocalDate.of(2021, 1, 1));
        assertEquals(201, m1Res.getResponse().getStatus());
        long m1 = mapper.readTree(m1Res.getResponse().getContentAsString()).path("membershipId").asLong();
        assertEquals(200, leaveMember(h1, m1, LocalDate.of(2100, 1, 1)).getResponse().getStatus());

        CountDownLatch tx1SnapshotOpened = new CountDownLatch(1);
        CountDownLatch tx2CommittedClosedPeriod = new CountDownLatch(1);

        // HouseholdService.cancelLeave already queried household/membership/change (opening Tx1 snapshot)
        // right before calling lockCoordinator.lockPerson(personId).
        doAnswer(inv -> {
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1SnapshotOpened.countDown();
                assertTrue(tx2CommittedClosedPeriod.await(15, TimeUnit.SECONDS));
            }
            return inv.callRealMethod();
        }).when(lockCoordinator).lockPerson(personId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD, () ->
                    mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave/cancel", h1, m1)
                                    .header("Authorization", bearer()))
                            .andReturn()));
            assertTrue(tx1SnapshotOpened.await(10, TimeUnit.SECONDS));

            // Tx2 creates AND closes a future period [2100-06-01, 2100-12-01) for the same person.
            MvcResult tx2Add = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> addMember(h2, personId, LocalDate.of(2100, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Add.getResponse().getStatus());
            long m2 = mapper.readTree(tx2Add.getResponse().getContentAsString())
                    .path("membershipId").asLong();
            assertEquals(200, pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveMember(h2, m2, LocalDate.of(2100, 12, 1))))
                    .get(15, TimeUnit.SECONDS).getResponse().getStatus());

            tx2CommittedClosedPeriod.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("CANCELLATION_CONFLICTS_MEMBERSHIP", errorCode(r1));
        }

        assertEquals(LocalDate.of(2100, 1, 1), memberships.findById(m1).orElseThrow().getValidTo());
        assertEquals(2, membershipsForPerson(personId).size());
    }

    @Test
    void moveInSerializesAndRejectsClosedUnitOverlapAcrossHouseholds() throws Exception {
        long h1 = createHousehold("CONC-U1A", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-U1B", LocalDate.of(2020, 1, 1));
        long unitId = createUnit("U1");

        CountDownLatch tx1AcquiredLock = new CountDownLatch(1);
        CountDownLatch allowTx1Proceed = new CountDownLatch(1);
        AtomicBoolean pausedOnce = new AtomicBoolean();

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName()) && pausedOnce.compareAndSet(false, true)) {
                tx1AcquiredLock.countDown();
                assertTrue(allowTx1Proceed.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(lockCoordinator).lockUnit(unitId);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> moveIn(h1, unitId, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1AcquiredLock.await(10, TimeUnit.SECONDS));

            Future<MvcResult> tx2 = pool.submit(() -> runNamed(TX2_THREAD, () -> {
                MvcResult movedIn = moveIn(h2, unitId, LocalDate.of(2025, 6, 1));
                if (movedIn.getResponse().getStatus() == 201) {
                    long occ2 = mapper.readTree(movedIn.getResponse().getContentAsString())
                            .path("occupancyId").asLong();
                    leaveOccupancy(h2, occ2, LocalDate.of(2025, 12, 1));
                }
                return movedIn;
            }));

            Thread.sleep(250);
            assertFalse(tx2.isDone(), "Tx2 must block on ResidencyLock for the same Unit");

            allowTx1Proceed.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            MvcResult r2 = tx2.get(15, TimeUnit.SECONDS);

            assertEquals(201, r1.getResponse().getStatus());
            assertEquals(409, r2.getResponse().getStatus());
            assertEquals("UNIT_OCCUPANCY_OVERLAP", errorCode(r2));
        }

        List<HouseholdOccupancy> all = occupanciesForUnit(unitId);
        assertEquals(1, all.size());
        assertEquals(h1, all.getFirst().getHousehold().getId());
    }

    @Test
    void moveInAndTransferRejectClosedUnitOverlapCommittedAfterTx1SnapshotStarted() throws Exception {
        long h1 = createHousehold("CONC-U2A", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-U2B", LocalDate.of(2020, 1, 1));
        long unitA = createUnit("U2A");
        long unitB = createUnit("U2B");

        CountDownLatch tx1MoveSnapshot = new CountDownLatch(1);
        CountDownLatch tx2MoveCommitted = new CountDownLatch(1);
        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1MoveSnapshot.countDown();
                assertTrue(tx2MoveCommitted.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(unitLookup).findSummary(unitA);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> moveIn(h1, unitA, LocalDate.of(2025, 1, 1))));
            assertTrue(tx1MoveSnapshot.await(10, TimeUnit.SECONDS));

            MvcResult tx2Move = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> moveIn(h2, unitA, LocalDate.of(2025, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Move.getResponse().getStatus());
            long occ2 = mapper.readTree(tx2Move.getResponse().getContentAsString())
                    .path("occupancyId").asLong();
            assertEquals(200, pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveOccupancy(h2, occ2, LocalDate.of(2025, 12, 1))))
                    .get(15, TimeUnit.SECONDS).getResponse().getStatus());

            tx2MoveCommitted.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("UNIT_OCCUPANCY_OVERLAP", errorCode(r1));
        }

        assertEquals(201, moveIn(h1, unitA, LocalDate.of(2026, 1, 1)).getResponse().getStatus());
        CountDownLatch tx1TransferSnapshot = new CountDownLatch(1);
        CountDownLatch tx2TransferCommitted = new CountDownLatch(1);
        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1TransferSnapshot.countDown();
                assertTrue(tx2TransferCommitted.await(15, TimeUnit.SECONDS));
            }
            return res;
        }).when(unitLookup).findSummary(unitB);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD,
                    () -> transferOccupancy(h1, unitB, LocalDate.of(2026, 2, 1))));
            assertTrue(tx1TransferSnapshot.await(10, TimeUnit.SECONDS));

            MvcResult tx2Move = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> moveIn(h2, unitB, LocalDate.of(2026, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Move.getResponse().getStatus());
            long occB = mapper.readTree(tx2Move.getResponse().getContentAsString())
                    .path("occupancyId").asLong();
            assertEquals(200, pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveOccupancy(h2, occB, LocalDate.of(2026, 12, 1))))
                    .get(15, TimeUnit.SECONDS).getResponse().getStatus());

            tx2TransferCommitted.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("UNIT_OCCUPANCY_OVERLAP", errorCode(r1));
        }

        assertEquals(unitA, occupancies.findByHousehold_IdAndValidToIsNull(h1).orElseThrow().getUnitId());
        List<HouseholdOccupancy> unitBOccs = occupanciesForUnit(unitB);
        assertEquals(1, unitBOccs.size());
        assertEquals(h2, unitBOccs.getFirst().getHousehold().getId());
    }

    @Test
    void cancelOccupancyTransferRejectsClosedUnitOverlapCommittedAfterTx1SnapshotStarted()
            throws Exception {
        long h1 = createHousehold("CONC-OC1", LocalDate.of(2020, 1, 1));
        long h2 = createHousehold("CONC-OC2", LocalDate.of(2020, 1, 1));
        long unitA = createUnit("OCA");
        long unitB = createUnit("OCB");

        MvcResult moveRes = moveIn(h1, unitA, LocalDate.of(2020, 1, 1));
        assertEquals(201, moveRes.getResponse().getStatus());
        long sourceId = mapper.readTree(moveRes.getResponse().getContentAsString()).path("occupancyId").asLong();

        MvcResult transferRes = transferOccupancy(h1, unitB, LocalDate.of(2100, 1, 1));
        assertEquals(200, transferRes.getResponse().getStatus());
        long targetId = mapper.readTree(transferRes.getResponse().getContentAsString())
                .path("occupancyId").asLong();
        long transferChangeId = occupancies.findById(targetId).orElseThrow().getOriginChangeId();

        CountDownLatch tx1SnapshotOpened = new CountDownLatch(1);
        CountDownLatch tx2CommittedClosedPeriod = new CountDownLatch(1);
        // HouseholdOccupancyService.cancel already read household/change/target/source (opening Tx1 snapshot)
        // right before calling lockCoordinator.lockUnit(unitA).
        doAnswer(inv -> {
            if (TX1_THREAD.equals(Thread.currentThread().getName())) {
                tx1SnapshotOpened.countDown();
                assertTrue(tx2CommittedClosedPeriod.await(15, TimeUnit.SECONDS));
            }
            return inv.callRealMethod();
        }).when(lockCoordinator).lockUnit(unitA);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> tx1 = pool.submit(() -> runNamed(TX1_THREAD, () ->
                    mvc.perform(post("/api/v1/households/{id}/occupancy-changes/{cid}/cancel",
                                    h1, transferChangeId)
                                    .header("Authorization", bearer()))
                            .andReturn()));
            assertTrue(tx1SnapshotOpened.await(10, TimeUnit.SECONDS));

            // Tx2 creates AND closes [2100-06-01, 2100-12-01) on unitA after Tx1 opened its snapshot.
            MvcResult tx2Move = pool.submit(() -> runNamed(TX2_THREAD,
                    () -> moveIn(h2, unitA, LocalDate.of(2100, 6, 1)))).get(15, TimeUnit.SECONDS);
            assertEquals(201, tx2Move.getResponse().getStatus());
            long occ2 = mapper.readTree(tx2Move.getResponse().getContentAsString())
                    .path("occupancyId").asLong();
            assertEquals(200, pool.submit(() -> runNamed(TX2_THREAD,
                    () -> leaveOccupancy(h2, occ2, LocalDate.of(2100, 12, 1))))
                    .get(15, TimeUnit.SECONDS).getResponse().getStatus());

            tx2CommittedClosedPeriod.countDown();
            MvcResult r1 = tx1.get(15, TimeUnit.SECONDS);
            assertEquals(409, r1.getResponse().getStatus());
            assertEquals("OCCUPANCY_OVERLAP", errorCode(r1));
        }

        assertTrue(occupancies.findById(targetId).isPresent());
        assertEquals(LocalDate.of(2100, 1, 1), occupancies.findById(sourceId).orElseThrow().getValidTo());
        assertEquals(null, occupancyChanges.findById(transferChangeId).orElseThrow().getCancelledAt());
        assertEquals(2, occupanciesForUnit(unitA).size());
    }

    private <T> T runNamed(String name, ThrowingSupplier<T> action) throws Exception {
        Thread current = Thread.currentThread();
        String previous = current.getName();
        current.setName(name);
        try {
            return action.get();
        } finally {
            current.setName(previous);
        }
    }

    private List<HouseholdMembership> membershipsForPerson(long personId) {
        return memberships.findAll().stream()
                .filter(m -> Long.valueOf(personId).equals(m.getPersonId()))
                .toList();
    }

    private List<HouseholdOccupancy> occupanciesForUnit(long unitId) {
        return occupancies.findAll().stream()
                .filter(o -> Long.valueOf(unitId).equals(o.getUnitId()))
                .toList();
    }

    private long createHousehold(String codePrefix, LocalDate validFrom) throws Exception {
        long headId = fixtures.createPerson(token, "Head " + codePrefix);
        MvcResult result = createHouseholdRaw(
                codePrefix + "-" + fixtures.suffix().substring(0, 6), headId, validFrom);
        assertEquals(201, result.getResponse().getStatus());
        return mapper.readTree(result.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private MvcResult createHouseholdRaw(String code, long headPersonId, LocalDate validFrom)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/households")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new CreateHouseholdRequest(code, headPersonId, validFrom))))
                .andReturn();
        if (result.getResponse().getStatus() == 201) {
            fixtures.trackHousehold(mapper.readTree(result.getResponse().getContentAsString())
                    .path("householdId").asLong());
        }
        return result;
    }

    private long createUnit(String codePrefix) throws Exception {
        return fixtures.createUnit(token,
                codePrefix + "-" + fixtures.suffix().substring(0, 8),
                UnitType.APARTMENT, true);
    }

    private MvcResult addMember(long householdId, long personId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new AddHouseholdMemberRequest(personId, validFrom))))
                .andReturn();
    }

    private MvcResult leaveMember(long householdId, long membershipId, LocalDate validTo) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/memberships/{mid}/leave", householdId, membershipId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveHouseholdMemberRequest(validTo))))
                .andReturn();
    }

    private MvcResult moveIn(long householdId, long unitId, LocalDate validFrom) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new MoveInRequest(unitId, validFrom))))
                .andReturn();
    }

    private MvcResult transferOccupancy(long householdId, long unitId, LocalDate transferDate)
            throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/transfer", householdId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(
                                new TransferOccupancyRequest(unitId, transferDate))))
                .andReturn();
    }

    private MvcResult leaveOccupancy(long householdId, long occupancyId, LocalDate validTo) throws Exception {
        return mvc.perform(post("/api/v1/households/{id}/occupancies/{oid}/leave", householdId, occupancyId)
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LeaveOccupancyRequest(validTo))))
                .andReturn();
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

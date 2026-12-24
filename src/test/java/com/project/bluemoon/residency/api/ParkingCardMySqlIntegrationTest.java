package com.project.bluemoon.residency.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import com.project.bluemoon.residency.support.ResidencyTestFixtures;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class ParkingCardMySqlIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TransactionTemplate transactions;
    @Autowired Clock clock;
    @Autowired HouseholdRepository households;
    @Autowired HouseholdMembershipRepository memberships;
    @Autowired HouseholdChangeRepository changes;
    @Autowired HouseholdOccupancyRepository occupancies;
    @Autowired HouseholdOccupancyChangeRepository occupancyChanges;
    @Autowired ResidencyLockRepository locks;
    @Autowired ParkingCardLookup lookup;

    private ResidencyTestFixtures fixtures;
    private String manager;
    private String suffix;

    @BeforeEach
    void setup() throws Exception {
        fixtures = new ResidencyTestFixtures(mvc, mapper, jdbc, passwordEncoder, transactions, clock,
                households, memberships, changes, occupancies, occupancyChanges, locks);
        manager = fixtures.createActiveAccount("MANAGER", "parking").token();
        suffix = fixtures.suffix().substring(0, 8);
    }

    @AfterEach
    void cleanup() {
        fixtures.cleanup();
    }

    @Test
    void residentLifecycleAuthorizationDuplicatesClosureAndNotifications() throws Exception {
        var user = fixtures.createActiveAccount("USER", "parking");
        var stranger = fixtures.createActiveAccount("USER", "parking-stranger");
        LocalDate start = fixtures.today().minusDays(14);
        String path = "/api/v1/parking-cards";
        var input = Map.of("vehicleType", "MOTORBIKE", "licensePlate", "  pc-" + suffix + " ");
        mvc.perform(post(path + "/requests").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(input))).andExpect(status().isUnauthorized());
        send(path + "/requests", manager, input, 403);
        send(path + "/requests", user.token(), input, 404);
        long household = createHousehold(user.personId(), "A", start);
        send(path + "/requests", user.token(), input, 409);
        long unit = newUnit("A");
        moveIn(household, unit, start);
        long id = send(path + "/requests", user.token(), input, 201).path("cardId").asLong();
        send(path + "/requests", user.token(), input, 409);
        assertEquals("HOUSEHOLD_HAS_OPEN_PARKING_CARDS",
                send("/api/v1/households/" + household + "/close", manager,
                        Map.of("closedOn", fixtures.today()), 409).path("errorCode").asText());
        mvc.perform(get(path + "/" + id).header("Authorization", "Bearer " + stranger.token()))
                .andExpect(status().isNotFound());
        send(path + "/" + id + "/cancel", stranger.token(), Map.of(), 404);
        assertEquals(Set.of("Có yêu cầu thẻ gửi xe mới"), parkingNotifications(manager, id));
        assertEquals("CANCELLED", send(path + "/" + id + "/cancel", user.token(), Map.of(), 200).path("status").asText());

        long rejected = send(path + "/requests", user.token(), input, 201).path("cardId").asLong();
        send(path + "/" + rejected + "/reject", manager, Map.of("reason", " "), 400);
        send(path + "/" + rejected + "/reject", manager, Map.of("reason", "Missing document"), 200);
        assertEquals(Set.of("Đã từ chối yêu cầu thẻ gửi xe"), parkingNotifications(user.token(), rejected));

        long approved = send(path + "/requests", user.token(), input, 201).path("cardId").asLong();
        send(path + "/" + approved + "/approve", user.token(), Map.of("cardNumber", "C-" + suffix), 403);
        send(path + "/" + approved + "/approve", manager, Map.of("cardNumber", "C-" + suffix), 200);
        send(path + "/requests", user.token(), input, 409);
        assertEquals("HOUSEHOLD_HAS_OPEN_PARKING_CARDS",
                send("/api/v1/households/" + household + "/close", manager,
                        Map.of("closedOn", fixtures.today()), 409).path("errorCode").asText());
        assertEquals("PARKING_CARD_NUMBER_EXISTS",
                send("/api/v1/households/" + household + "/parking-cards", manager,
                        Map.of("vehicleType", "CAR", "licensePlate", "C2-" + suffix, "cardNumber", "C-" + suffix),
                        409).path("errorCode").asText());
        assertEquals(Set.of("Đã duyệt thẻ gửi xe"), parkingNotifications(user.token(), approved));
        send(path + "/" + approved + "/revoke", manager, Map.of("reason", "Replaced"), 200);
        assertEquals(Set.of("Đã duyệt thẻ gửi xe", "Đã vô hiệu hóa thẻ gửi xe"),
                parkingNotifications(user.token(), approved));
        send(path + "/" + approved + "/approve", manager, Map.of("cardNumber", "C-" + suffix), 409);
        mvc.perform(get(path + "/my").header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk());
    }

    @Test
    void approvalAndCounterIssueCheckTheStartDateAndNormalizeCardNumbers() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-residence");
        LocalDate today = fixtures.today();
        LocalDate moveInDate = today.minusDays(7);
        long household = createHousehold(resident.personId(), "D", moveInDate.minusDays(1));
        long occupancy = moveIn(household, newUnit("D"), moveInDate);
        String issuePath = "/api/v1/households/" + household + "/parking-cards";
        String cardNumber = "d-" + "a".repeat(38);
        var issueInput = Map.of("vehicleType", "CAR", "licensePlate", "D-" + suffix,
                "cardNumber", "  " + cardNumber + "  ", "validFrom", moveInDate.minusDays(1));
        assertEquals("PARKING_CARD_RESIDENCE_REQUIRED",
                send(issuePath, manager, issueInput, 409).path("errorCode").asText());

        long pending = send("/api/v1/parking-cards/requests", resident.token(),
                Map.of("vehicleType", "MOTORBIKE", "licensePlate", "R-" + suffix), 201).path("cardId").asLong();
        send("/api/v1/households/" + household + "/occupancies/" + occupancy + "/leave", manager,
                Map.of("validTo", today), 200);
        String approval = "/api/v1/parking-cards/" + pending + "/approve";
        assertEquals("PARKING_CARD_RESIDENCE_REQUIRED", send(approval, manager,
                Map.of("cardNumber", "unused", "validFrom", today), 409).path("errorCode").asText());
        assertEquals("R-" + "B".repeat(38), send(approval, manager,
                Map.of("cardNumber", "  r-" + "b".repeat(38) + "  ", "validFrom", moveInDate),
                200).path("cardNumber").asText());
        assertEquals("D-" + "A".repeat(38), send(issuePath, manager,
                Map.of("vehicleType", "CAR", "licensePlate", "D-" + suffix,
                        "cardNumber", "  " + cardNumber + "  ", "validFrom", moveInDate),
                201).path("cardNumber").asText());
    }

    @Test
    void replacementCannotOverlapRevokedCardButCanStartOnItsEndDate() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-replacement");
        LocalDate moveInDate = LocalDate.of(2026, 4, 1);
        long household = createHousehold(resident.personId(), "E", moveInDate);
        long unit = newUnit("E");
        moveIn(household, unit, moveInDate);
        String plate = "E-" + suffix;
        String issuePath = "/api/v1/households/" + household + "/parking-cards";
        LocalDate end = LocalDate.of(2026, 6, 15);
        long original = send(issuePath, manager, Map.of("vehicleType", "MOTORBIKE", "licensePlate", plate,
                "cardNumber", "OLD-" + suffix, "validFrom", "2026-05-01"), 201).path("cardId").asLong();
        revoke(original, end);

        for (String from : List.of("2026-05-20", "2026-04-20")) {
            assertEquals("PARKING_CARD_PERIOD_OVERLAP", send(issuePath, manager, Map.of(
                    "vehicleType", "MOTORBIKE", "licensePlate", plate, "cardNumber", "NEW-" + suffix,
                    "validFrom", from), 409).path("errorCode").asText());
        }

        long pending = send("/api/v1/parking-cards/requests", resident.token(),
                Map.of("vehicleType", "MOTORBIKE", "licensePlate", plate), 201).path("cardId").asLong();
        String approve = "/api/v1/parking-cards/" + pending + "/approve";
        for (String from : List.of("2026-05-20", "2026-04-20")) {
            assertEquals("PARKING_CARD_PERIOD_OVERLAP", send(approve, manager,
                    Map.of("cardNumber", "NEW-" + suffix, "validFrom", from), 409)
                    .path("errorCode").asText());
        }
        assertEquals("ACTIVE", send(approve, manager, Map.of("cardNumber", "NEW-" + suffix, "validFrom", end),
                200).path("status").asText());
        revoke(pending, end);
        send(issuePath, manager, Map.of("vehicleType", "MOTORBIKE", "licensePlate", plate,
                "cardNumber", "COUNTER-" + suffix, "validFrom", end), 201);

        assertEquals(Map.of(unit, new UnitVehicleCounts(1, 0)),
                lookup.countEffectiveCardsByUnitOn(List.of(unit), LocalDate.of(2026, 6, 1)));
        assertEquals(Map.of(unit, new UnitVehicleCounts(1, 0)),
                lookup.countEffectiveCardsByUnitOn(List.of(unit), end));
    }

    @Test
    void cardRevokedOnItsStartDateDoesNotReserveAnEffectivePeriod() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-empty-period");
        LocalDate from = fixtures.today().minusDays(1);
        long household = createHousehold(resident.personId(), "F", from);
        long unit = newUnit("F");
        moveIn(household, unit, from);
        String path = "/api/v1/households/" + household + "/parking-cards";
        var input = Map.of("vehicleType", "CAR", "licensePlate", "F-" + suffix,
                "cardNumber", "F-" + suffix, "validFrom", from);
        long original = send(path, manager, input, 201).path("cardId").asLong();
        revoke(original, from);
        assertEquals(Map.of(), lookup.countEffectiveCardsByUnitOn(List.of(unit), from));
        send(path, manager, input, 201);
        assertEquals(Map.of(unit, new UnitVehicleCounts(0, 1)), lookup.countEffectiveCardsByUnitOn(List.of(unit), from));
    }

    @Test
    void dayOneCountsUseRevokedCardAndHistoricalUnitAfterTransfer() throws Exception {
        var user = fixtures.createActiveAccount("USER", "parking-historical");
        LocalDate monthStart = fixtures.today().minusMonths(2).withDayOfMonth(1);
        assertEquals(Map.of(), lookup.countEffectiveCardsByUnitOn(null, monthStart));
        long household = createHousehold(user.personId(), "B", monthStart.minusDays(1));
        long first = newUnit("B");
        long next = newUnit("C");
        moveIn(household, first, monthStart.minusDays(1));
        long cardId = send("/api/v1/households/" + household + "/parking-cards", manager,
                Map.of("vehicleType", "MOTORBIKE", "licensePlate", "H-" + suffix,
                        "cardNumber", "H-" + suffix, "validFrom", monthStart.minusDays(1)), 201).path("cardId").asLong();
        send("/api/v1/households/" + household + "/occupancies/transfer", manager,
                Map.of("unitId", next, "transferDate", monthStart.plusDays(5)), 200);
        send("/api/v1/parking-cards/" + cardId + "/revoke", manager,
                Map.of("validTo", monthStart.plusDays(14), "reason", "Replaced"), 200);
        assertEquals(Map.of(first, new UnitVehicleCounts(1, 0)), lookup.countEffectiveCardsByUnitOn(List.of(first, next), monthStart));
        assertEquals(Map.of(next, new UnitVehicleCounts(1, 0)),
                lookup.countEffectiveCardsByUnitOn(List.of(first, next), monthStart.plusDays(5)));
        assertEquals(Map.of(), lookup.countEffectiveCardsByUnitOn(List.of(first, next), monthStart.plusMonths(1)));
    }

    @Test
    void futureParkingCardBlocksCancellingMoveInAndLeavingBeforeItsStart() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "future-parking");
        LocalDate moveIn = fixtures.today().plusDays(2);
        LocalDate cardStart = moveIn.plusDays(3);
        long household = createHousehold(resident.personId(), "G", fixtures.today().minusDays(1));
        String base = "/api/v1/households/" + household;
        long occupancy = moveIn(household, newUnit("G"), moveIn);
        String plate = "FUTURE-" + suffix.toUpperCase(Locale.ROOT);
        String number = "CARD-" + suffix.toUpperCase(Locale.ROOT);
        long cardId = send(base + "/parking-cards", manager,
                Map.of("vehicleType", "CAR", "licensePlate", plate, "cardNumber", number, "validFrom", cardStart),
                201).path("cardId").asLong();
        var history = mvc.perform(get(base + "/occupancy-changes").header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk()).andReturn();
        long changeId = mapper.readTree(history.getResponse().getContentAsString())
                .path("items").get(0).path("changeId").asLong();
        String cancelPath = base + "/occupancy-changes/" + changeId + "/cancel";
        JsonNode cancellation = send(cancelPath, manager, Map.of(), 409);
        assertEquals("OCCUPANCY_HAS_PARKING_CARDS", cancellation.path("errorCode").asText());
        assertTrue(cancellation.path("detail").asText().contains(number + " (FUTURE"
                + suffix.toUpperCase(Locale.ROOT) + ")"));
        assertEquals("OCCUPANCY_HAS_PARKING_CARDS",
                send(base + "/occupancies/" + occupancy + "/leave", manager, Map.of("validTo", cardStart), 409)
                        .path("errorCode").asText());

        String revokePath = "/api/v1/parking-cards/" + cardId + "/revoke";
        assertEquals("PARKING_CARD_INVALID_END",
                send(revokePath, manager, Map.of("validTo", fixtures.today(), "reason", "Cancelled"), 409)
                        .path("errorCode").asText());
        JsonNode cancelled = send(revokePath, manager, Map.of("reason", "Cancelled"), 200);
        assertEquals("REVOKED", cancelled.path("status").asText());
        assertEquals(cardStart.toString(), cancelled.path("validTo").asText());
        send(cancelPath, manager, Map.of(), 200);
        send(base + "/close", manager, Map.of("closedOn", fixtures.today()), 200);
    }

    @Test
    void leavingTodayRequiresRevokingCardsAlreadyInUse() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "leave-with-parking");
        LocalDate today = fixtures.today();
        long household = createHousehold(resident.personId(), "LEAVE", today.minusDays(7));
        long occupancy = moveIn(household, newUnit("LEAVE"), today.minusDays(6));
        String base = "/api/v1/households/" + household;
        String cardNumber = "CARD-" + suffix;
        String plate = "CAR-" + suffix;
        long card = send(base + "/parking-cards", manager, Map.of("vehicleType", "CAR", "licensePlate", plate,
                "cardNumber", cardNumber, "validFrom", today.minusDays(4)), 201).path("cardId").asLong();
        String leave = base + "/occupancies/" + occupancy + "/leave";
        JsonNode blocked = send(leave, manager, Map.of("validTo", today), 409);
        assertEquals("OCCUPANCY_HAS_PARKING_CARDS", blocked.path("errorCode").asText());
        assertTrue(blocked.path("detail").asText().contains(
                (cardNumber + " (CAR" + suffix + ")").toUpperCase(Locale.ROOT)));
        revoke(card, today);
        send(leave, manager, Map.of("validTo", today), 200);
    }

    @Test
    void parkingSearchFiltersBeforePagingAndRetainsSingleValueParameters() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-search");
        LocalDate today = fixtures.today();
        long household = createHousehold(resident.personId(), "SEARCH", today.minusDays(7));
        moveIn(household, newUnit("SEARCH"), today.minusDays(6));
        String issue = "/api/v1/households/" + household + "/parking-cards";
        long car = send(issue, manager, Map.of("vehicleType", "CAR", "licensePlate", "CA-" + suffix,
                "cardNumber", "CA-" + suffix, "validFrom", today.minusDays(3)), 201).path("cardId").asLong();
        long motorbike = send(issue, manager, Map.of("vehicleType", "MOTORBIKE", "licensePlate", "MB-" + suffix,
                "cardNumber", "MB-" + suffix, "validFrom", today.minusDays(1)), 201).path("cardId").asLong();
        revoke(motorbike, today);
        send(issue, manager, Map.of("vehicleType", "CAR", "licensePlate", "OUT-" + suffix,
                "cardNumber", "OUT-" + suffix, "validFrom", today), 201);

        mvc.perform(get("/api/v1/parking-cards").header("Authorization", "Bearer " + manager)
                        .param("householdId", Long.toString(household)).param("size", "1")
                        .param("statuses", "ACTIVE,REVOKED").param("vehicleTypes", "CAR", "MOTORBIKE")
                        .param("validFromFrom", today.minusDays(3).toString())
                        .param("validFromTo", today.minusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].cardId").value(motorbike));
        mvc.perform(get("/api/v1/parking-cards").header("Authorization", "Bearer " + manager)
                        .param("householdId", Long.toString(household)).param("status", "ACTIVE")
                        .param("vehicleType", "CAR").param("validFromTo", today.minusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].cardId").value(car));
        mvc.perform(get("/api/v1/parking-cards").header("Authorization", "Bearer " + manager)
                        .param("validFromFrom", today.toString()).param("validFromTo", today.minusDays(1).toString()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("INVALID_DATE_RANGE"));
    }

    @Test
    void revokedCardReservesPhysicalNumberUntilItsExclusiveEnd() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "prior-card-number");
        LocalDate today = fixtures.today();
        LocalDate cutoff = today.minusDays(1);
        long household = createHousehold(resident.personId(), "H", today.minusDays(5));
        moveIn(household, newUnit("H"), today.minusDays(5));
        String issue = "/api/v1/households/" + household + "/parking-cards";
        String number = "PHYSICAL-" + suffix;
        long previous = send(issue, manager, Map.of("vehicleType", "CAR", "licensePlate", "OLD-" + suffix,
                "cardNumber", number, "validFrom", today.minusDays(4)), 201).path("cardId").asLong();
        assertEquals("PARKING_CARD_INVALID_END",
                send("/api/v1/parking-cards/" + previous + "/revoke", manager,
                        Map.of("validTo", today.plusDays(1), "reason", "Replaced"), 409)
                        .path("errorCode").asText());
        revoke(previous, cutoff);

        assertEquals("PARKING_CARD_NUMBER_EXISTS", send(issue, manager,
                Map.of("vehicleType", "CAR", "licensePlate", "NEXT-" + suffix,
                        "cardNumber", number, "validFrom", cutoff.minusDays(1)), 409).path("errorCode").asText());
        long pending = send("/api/v1/parking-cards/requests", resident.token(),
                Map.of("vehicleType", "CAR", "licensePlate", "NEXT-" + suffix), 201).path("cardId").asLong();
        String approve = "/api/v1/parking-cards/" + pending + "/approve";
        assertEquals("PARKING_CARD_NUMBER_EXISTS", send(approve, manager,
                Map.of("cardNumber", number, "validFrom", cutoff.minusDays(1)), 409).path("errorCode").asText());
        assertEquals("ACTIVE", send(approve, manager,
                Map.of("cardNumber", number, "validFrom", cutoff), 200).path("status").asText());
        revoke(pending, cutoff);
        send(issue, manager, Map.of("vehicleType", "CAR", "licensePlate", "THIRD-" + suffix,
                "cardNumber", number, "validFrom", cutoff), 201);
    }

    @Test
    void householdClosureCannotCutThroughARevokedCardPeriod() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "closing-parking");
        LocalDate today = fixtures.today();
        LocalDate expiry = today.minusDays(1);
        long household = createHousehold(resident.personId(), "J", today.minusDays(10));
        long occupancy = moveIn(household, newUnit("J"), today.minusDays(9));
        String base = "/api/v1/households/" + household;
        long cardId = send(base + "/parking-cards", manager,
                Map.of("vehicleType", "CAR", "licensePlate", "J-" + suffix, "cardNumber", "J-" + suffix,
                        "validFrom", today.minusDays(8)), 201).path("cardId").asLong();
        revoke(cardId, expiry);
        send(base + "/occupancies/" + occupancy + "/leave", manager, Map.of("validTo", today.minusDays(4)), 200);

        assertEquals("HOUSEHOLD_HAS_OPEN_PARKING_CARDS",
                send(base + "/close", manager, Map.of("closedOn", expiry.minusDays(1)), 409)
                        .path("errorCode").asText());
        send(base + "/close", manager, Map.of("closedOn", expiry), 200);
    }

    @Test
    void canonicalizesPlatesForBothReservationAndSearch() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-canonical");
        LocalDate from = fixtures.today().minusDays(3);
        long household = createHousehold(resident.personId(), "CAN", from);
        moveIn(household, newUnit("CAN"), from);
        String issue = "/api/v1/households/" + household + "/parking-cards";
        var original = send(issue, manager, Map.of(
                "vehicleType", "CAR", "licensePlate", "51K74625", "cardNumber", " demo-pc-001 "), 201);
        assertEquals("51K74625", original.path("licensePlate").asText());
        assertEquals("DEMO-PC-001", original.path("cardNumber").asText());

        assertEquals("PARKING_CARD_PLATE_EXISTS", send(issue, manager, Map.of(
                "vehicleType", "CAR", "licensePlate", "51K-746.25", "cardNumber", "DEMO-PC-002"),
                409).path("errorCode").asText());
        assertEquals("PARKING_CARD_PLATE_EXISTS", send("/api/v1/parking-cards/requests", resident.token(),
                Map.of("vehicleType", "CAR", "licensePlate", " 51k 746.25 "),
                409).path("errorCode").asText());
        mvc.perform(get("/api/v1/parking-cards").param("licensePlate", "51K-746.25")
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].cardId").value(original.path("cardId").asLong()))
                .andExpect(jsonPath("$.items[0].licensePlate").value("51K74625"));
    }

    @Test
    void partialPlateSearchMatchesLegacyAndCanonicalPlates() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-legacy-plate");
        LocalDate from = fixtures.today().minusDays(2);
        long household = createHousehold(resident.personId(), "LEGACY", from);
        moveIn(household, newUnit("LEGACY"), from);
        String issue = "/api/v1/households/" + household + "/parking-cards";
        String prefix = "D" + suffix;
        long legacyId = send(issue, manager, Map.of(
                "vehicleType", "MOTORBIKE", "licensePlate", prefix + "XM001", "cardNumber", "OLD-" + suffix),
                201).path("cardId").asLong();
        long canonicalId = send(issue, manager, Map.of(
                "vehicleType", "MOTORBIKE", "licensePlate", prefix + "XM002", "cardNumber", "NEW-" + suffix),
                201).path("cardId").asLong();
        send(issue, manager, Map.of(
                "vehicleType", "MOTORBIKE", "licensePlate", prefix + "OT001", "cardNumber", "OTHER-" + suffix), 201);

        String legacyPlate = prefix.toLowerCase(Locale.ROOT) + "-XM. 001";
        String update = new ClassPathResource("residency/set_legacy_parking_license_plate.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertEquals(1, jdbc.update(update, legacyPlate, legacyId));

        for (String query : List.of(prefix + "-XM", prefix.toLowerCase(Locale.ROOT) + " xm", prefix + "XM")) {
            mvc.perform(get("/api/v1/parking-cards").header("Authorization", "Bearer " + manager)
                            .param("householdId", Long.toString(household)).param("licensePlate", query))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.items[0].cardId").value(canonicalId))
                    .andExpect(jsonPath("$.items[1].cardId").value(legacyId))
                    .andExpect(jsonPath("$.items[1].licensePlate").value(legacyPlate));
        }
    }

    @Test
    void householdCannotReserveUnlimitedPlatesWithPendingRequests() throws Exception {
        var resident = fixtures.createActiveAccount("USER", "parking-limit");
        LocalDate from = fixtures.today().minusDays(3);
        long household = createHousehold(resident.personId(), "LIM", from);
        moveIn(household, newUnit("LIM"), from);
        long first = 0;
        for (int i = 0; i < 5; i++) {
            long id = send("/api/v1/parking-cards/requests", resident.token(),
                    Map.of("vehicleType", "CAR", "licensePlate", "LIM" + i + suffix), 201).path("cardId").asLong();
            first = first == 0 ? id : first;
        }
        var sixth = Map.of("vehicleType", "CAR", "licensePlate", "LIM5" + suffix);

        assertEquals("PARKING_CARD_PENDING_LIMIT",
                send("/api/v1/parking-cards/requests", resident.token(), sixth, 409).path("errorCode").asText());
        send("/api/v1/parking-cards/" + first + "/cancel", resident.token(), Map.of(), 200);
        send("/api/v1/parking-cards/requests", resident.token(), sixth, 201);
    }

    private long createHousehold(long personId, String key, LocalDate from) throws Exception {
        long id = send("/api/v1/households", manager,
                Map.of("headPersonId", personId, "householdCode", "PK-" + key + "-" + suffix, "validFrom", from),
                201).path("householdId").asLong();
        fixtures.trackHousehold(id);
        return id;
    }

    private long newUnit(String key) throws Exception {
        return fixtures.createUnit(manager, "PK-" + key + "-" + suffix, UnitType.APARTMENT, true);
    }

    private long moveIn(long household, long unit, LocalDate from) throws Exception {
        return send("/api/v1/households/" + household + "/occupancies", manager,
                Map.of("unitId", unit, "validFrom", from), 201).path("occupancyId").asLong();
    }

    private void revoke(long cardId, LocalDate on) throws Exception {
        send("/api/v1/parking-cards/" + cardId + "/revoke", manager, Map.of("validTo", on, "reason", "Replaced"), 200);
    }

    private Set<String> parkingNotifications(String token, long id) throws Exception {
        var result = mvc.perform(get("/api/v1/notifications/my").param("size", "100")
                        .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn();
        Set<String> references = new HashSet<>();
        for (JsonNode item : mapper.readTree(result.getResponse().getContentAsString()).path("items")) {
            if (item.path("referenceId").asLong() == id
                    && "PARKING_CARD".equals(item.path("referenceType").asText())) {
                references.add(item.path("title").asText());
            }
        }
        return references;
    }

    private JsonNode send(String path, String token, Map<String, ?> input, int expected) throws Exception {
        var result = mvc.perform(post(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(input))).andReturn();
        assertEquals(expected, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return mapper.readTree(result.getResponse().getContentAsString());
    }
}

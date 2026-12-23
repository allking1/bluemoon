package com.project.bluemoon.residency.service;

import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.api.ParkingCardAccess.BillingContext;
import com.project.bluemoon.residency.api.ParkingCardAccess.ResidencePeriod;
import com.project.bluemoon.residency.api.ParkingCardDecisionEvent;
import com.project.bluemoon.residency.api.ParkingCardDecisionEvent.Decision;
import com.project.bluemoon.residency.api.ParkingCardRequestedEvent;
import com.project.bluemoon.residency.api.UnitVehicleCounts;
import com.project.bluemoon.residency.dto.request.ParkingCardRequests;
import com.project.bluemoon.residency.dto.response.ParkingCardAccessChangeResponse;
import com.project.bluemoon.residency.dto.response.ParkingCardResponse;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.ParkingCard;
import com.project.bluemoon.residency.entity.ParkingCardAccessChange;
import com.project.bluemoon.residency.entity.ParkingCardStatus;
import com.project.bluemoon.residency.entity.ParkingVehicleType;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ParkingCardAccessChangeRepository;
import com.project.bluemoon.residency.repository.ParkingCardRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.security.CurrentAccount.ActiveAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParkingCardService {
    static final List<ParkingCardStatus> OPEN_STATUSES = List.of(ParkingCardStatus.PENDING, ParkingCardStatus.ACTIVE);
    private static final List<ParkingCardStatus> ISSUED_STATUSES = List.of(ParkingCardStatus.ACTIVE, ParkingCardStatus.REVOKED);
    private static final int MAX_PENDING_REQUESTS_PER_HOUSEHOLD = 5;
    private static final UnitVehicleCounts ZERO_COUNTS = new UnitVehicleCounts(0, 0);

    private final ParkingCardRepository cards;
    private final ParkingCardAccessChangeRepository accessChanges;
    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdOccupancyRepository occupancies;
    private final UnitLookup units;
    private final CurrentAccount currentAccount;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ResidencyDeadlockRetryExecutor writes;

    public ParkingCardService(ParkingCardRepository cards, HouseholdRepository households,
                              HouseholdMembershipRepository memberships, HouseholdOccupancyRepository occupancies,
                              UnitLookup units, CurrentAccount currentAccount, Clock clock,
                              ApplicationEventPublisher events, ResidencyDeadlockRetryExecutor writes,
                              ParkingCardAccessChangeRepository accessChanges) {
        this.cards = cards;
        this.accessChanges = accessChanges;
        this.households = households;
        this.memberships = memberships;
        this.occupancies = occupancies;
        this.units = units;
        this.currentAccount = currentAccount;
        this.clock = clock;
        this.events = events;
        this.writes = writes;
    }

    public ParkingCardResponse submit(ParkingCardRequests.Submit request) {
        ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        return writes.executeReadCommitted(() -> {
            LocalDate on = today();
            long householdId = requireMyHousehold(actor, on);
            lockActiveHousehold(householdId);
            assertCurrentMembership(actor, householdId, on);
            requireEligibleResidence(householdId, on);
            // Hộ đang bị khóa nên các đơn gửi đồng thời không vượt được giới hạn.
            if (cards.countByHouseholdIdAndStatus(householdId, ParkingCardStatus.PENDING)
                    >= MAX_PENDING_REQUESTS_PER_HOUSEHOLD) {
                throw new ConflictException("PARKING_CARD_PENDING_LIMIT",
                        "Household has too many pending parking card requests");
            }
            ParkingCard card = newRequest(householdId, actor.personId(), actor.accountId(),
                    request.vehicleType(), request.licensePlate(), request.vehicleDescription());
            save(card);
            events.publishEvent(new ParkingCardRequestedEvent(
                    card.getId(), householdId, card.getVehicleType().name(), card.getLicensePlate()));
            return response(card);
        });
    }

    public ParkingCardResponse issue(long householdId, ParkingCardRequests.Issue request) {
        long actorId = currentAccount.requireActiveManager();
        return writes.executeReadCommitted(() -> {
            lockActiveHousehold(householdId);
            LocalDate validFrom = defaultDate(request.validFrom());
            requireEligibleResidence(householdId, validFrom);
            ParkingCard card = newRequest(householdId, null, actorId, request.vehicleType(),
                    request.licensePlate(), request.vehicleDescription());
            requireNoOverlappingPeriod(card.getLicensePlate(), null, validFrom);
            activate(card, request.cardNumber(), validFrom, null, actorId);
            return response(card);
        });
    }

    public ParkingCardResponse cancel(long cardId) {
        ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        return writes.executeReadCommitted(() -> {
            LocalDate on = today();
            long householdId = requireMyHousehold(actor, on);
            ParkingCard card = lockCard(cardId, householdId);
            assertCurrentMembership(actor, householdId, on);
            if (card.getRequestedByAccountId() != actor.accountId()) {
                throw notFound();
            }
            requireStatus(card, ParkingCardStatus.PENDING);
            card.cancel();
            return response(save(card));
        });
    }

    public ParkingCardResponse approve(long cardId, ParkingCardRequests.Approve request) {
        long actorId = currentAccount.requireActiveManager();
        return writes.executeReadCommitted(() -> {
            ParkingCard card = lockCard(cardId, null);
            requireStatus(card, ParkingCardStatus.PENDING);
            LocalDate validFrom = defaultDate(request.validFrom());
            requireEligibleResidence(card.getHouseholdId(), validFrom);
            activate(card, request.cardNumber(), validFrom, clean(request.reviewReason()), actorId);
            return publishDecision(card, Decision.APPROVED, card.getReviewReason());
        });
    }

    public ParkingCardResponse reject(long cardId, ParkingCardRequests.Reject request) {
        long actorId = currentAccount.requireActiveManager();
        return writes.executeReadCommitted(() -> {
            ParkingCard card = lockCard(cardId, null);
            requireStatus(card, ParkingCardStatus.PENDING);
            card.reject(request.reason().trim(), actorId, clock.instant());
            save(card);
            return publishDecision(card, Decision.REJECTED, card.getReviewReason());
        });
    }

    public ParkingCardResponse revoke(long cardId, ParkingCardRequests.Revoke request) {
        long actorId = currentAccount.requireActiveManager();
        return writes.executeReadCommitted(() -> {
            ParkingCard card = lockCard(cardId, null);
            requireStatus(card, ParkingCardStatus.ACTIVE);
            LocalDate today = today();
            LocalDate from = card.getValidFrom();
            boolean scheduled = from.isAfter(today);
            LocalDate to = request.validTo() == null ? (scheduled ? from : today) : request.validTo();
            if (scheduled ? !to.equals(from) : to.isBefore(from) || to.isAfter(today)) {
                throw new ConflictException("PARKING_CARD_INVALID_END", scheduled
                        ? "To cancel an unstarted card, its end date must equal its start date"
                        : "End date must be between the start date and today");
            }
            card.revoke(to, request.reason().trim(), actorId, clock.instant());
            save(card);
            return publishDecision(card, Decision.REVOKED, card.getRevokeReason());
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BillingContext lockForAccessChange(long cardId, boolean suspend) {
        currentAccount.requireActive(suspend ? "MANAGER" : "ACCOUNTANT");
        ParkingCard card = lockForAccessChange(cardId, suspend, today());
        List<ResidencePeriod> residencePeriods = occupancies.findByHousehold_Id(card.getHouseholdId()).stream()
                .map(occupancy -> new ResidencePeriod(
                        occupancy.getUnitId(), occupancy.getValidFrom(), occupancy.getValidTo()))
                .toList();
        return new BillingContext(card.getVehicleType() == ParkingVehicleType.MOTORBIKE,
                card.getValidFrom(), residencePeriods);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void changeAccess(long cardId, boolean suspend, String reason) {
        long actorId = currentAccount.requireActive(suspend ? "MANAGER" : "ACCOUNTANT");
        ParkingCard card = lockForAccessChange(cardId, suspend, today());
        card.setSuspended(suspend);
        accessChanges.save(new ParkingCardAccessChange(cardId, suspend, actorId, clock.instant(), reason.trim()));
    }

    private ParkingCard lockForAccessChange(long cardId, boolean suspend, LocalDate on) {
        ParkingCard card = lockCard(cardId, null);
        requireStatus(card, ParkingCardStatus.ACTIVE);
        if (card.isSuspended() == suspend || card.getValidFrom().isAfter(on)) {
            throw new ConflictException("PARKING_CARD_INVALID_STATUS",
                    "Parking card cannot change access from its current status");
        }
        requireEligibleResidence(card.getHouseholdId(), on);
        return card;
    }

    @Transactional(readOnly = true)
    public PageResponse<ParkingCardAccessChangeResponse> accessHistory(long cardId, int page, int size) {
        currentAccount.requireActiveViewer();
        if (!cards.existsById(cardId)) {
            throw notFound();
        }
        return PageResponse.from(accessChanges.findByCardId(cardId, pageRequest(page, size)),
                change -> new ParkingCardAccessChangeResponse(change.getId(), change.isSuspended(),
                        change.getActorAccountId(), change.getRecordedAt(), change.getReason()));
    }

    @Transactional(readOnly = true)
    public PageResponse<ParkingCardResponse> myCards(int page, int size) {
        ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        PageRequest pageable = pageRequest(page, size);
        List<Long> householdsForActor = currentHouseholds(actor, today());
        if (householdsForActor.isEmpty()) {
            return PageResponse.from(Page.empty(pageable));
        }
        return PageResponse.from(cards.findByHouseholdId(householdsForActor.getFirst(), pageable),
                ParkingCardService::response);
    }

    @Transactional(readOnly = true)
    public PageResponse<ParkingCardResponse> search(Long householdId, ParkingCardStatus status,
                                                     ParkingVehicleType type, String plate, String number,
                                                     Long unitId, List<ParkingCardStatus> statuses,
                                                     List<ParkingVehicleType> vehicleTypes, LocalDate validFromFrom,
                                                     LocalDate validFromTo, int page, int size) {
        currentAccount.requireActiveViewer();
        if (validFromFrom != null && validFromTo != null && validFromFrom.isAfter(validFromTo)) {
            throw new BusinessException("INVALID_DATE_RANGE", "The first date must be on or before the last date");
        }
        List<ParkingCardStatus> selectedStatuses = searchValues(statuses, status, ParkingCardStatus.values());
        List<ParkingVehicleType> selectedTypes = searchValues(vehicleTypes, type, ParkingVehicleType.values());
        String normalizedPlate = clean(ParkingCardRequests.normalizePlate(plate));
        return PageResponse.from(cards.search(householdId, selectedStatuses, selectedStatuses.contains(ParkingCardStatus.SUSPENDED),
                selectedTypes, normalizedPlate,
                uppercase(number), unitId, today(), validFromFrom, validFromTo, pageRequest(page, size)),
                ParkingCardService::response);
    }

    private static <T> List<T> searchValues(List<T> values, T single, T[] allValues) {
        if (values != null && !values.isEmpty()) {
            return values;
        }
        return single == null ? List.of(allValues) : List.of(single);
    }

    @Transactional(readOnly = true)
    public ParkingCardResponse get(long cardId) {
        ActiveAccount actor = currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
        ParkingCard card = cards.findById(cardId).orElseThrow(ParkingCardService::notFound);
        if (!actor.hasRole("MANAGER") && !actor.hasRole("ACCOUNTANT")
                && !currentHouseholds(actor, today()).contains(card.getHouseholdId())) {
            throw notFound();
        }
        return response(card);
    }

    @Transactional(readOnly = true)
    public Map<Long, UnitVehicleCounts> countEffectiveCardsByUnitOn(Collection<Long> unitIds, LocalDate on) {
        Objects.requireNonNull(on, "effectiveOn");
        if (unitIds == null || unitIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, UnitVehicleCounts> counts = new HashMap<>();
        for (var row : cards.countByUnitOn(unitIds, on, ISSUED_STATUSES)) {
            UnitVehicleCounts current = counts.getOrDefault(row.getUnitId(), ZERO_COUNTS);
            int count = Math.toIntExact(row.getCardCount());
            counts.put(row.getUnitId(), row.getVehicleType() == ParkingVehicleType.MOTORBIKE
                    ? new UnitVehicleCounts(count, current.carCount())
                    : new UnitVehicleCounts(current.motorbikeCount(), count));
        }
        return Map.copyOf(counts);
    }

    private ParkingCard lockCard(long cardId, Long allowedHouseholdId) {
        // Keep the lock order shared with household closure and membership changes.
        long householdId = cards.findHouseholdId(cardId).orElseThrow(ParkingCardService::notFound);
        if (allowedHouseholdId != null && allowedHouseholdId != householdId) {
            throw notFound();
        }
        lockActiveHousehold(householdId);
        return cards.lockById(cardId).orElseThrow(ParkingCardService::notFound);
    }

    private void lockActiveHousehold(long householdId) {
        var household = households.findByIdForUpdate(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        if (household.getStatus() != HouseholdStatus.ACTIVE) {
            throw new ConflictException("HOUSEHOLD_CLOSED", "Household is already closed");
        }
    }

    private void requireEligibleResidence(long householdId, LocalDate on) {
        var occupancy = occupancies.findEffectiveByHouseholdId(householdId, on).stream().findFirst()
                .orElseThrow(ParkingCardService::needsResidence);
        UnitSummary unit = units.findSummary(occupancy.getUnitId());
        if (unit.unitType() != UnitType.APARTMENT && unit.unitType() != UnitType.PENTHOUSE) {
            throw needsResidence();
        }
    }

    private List<Long> currentHouseholds(ActiveAccount actor, LocalDate on) {
        return actor.personId() == null ? List.of()
                : memberships.findActiveHouseholdIdsByPersonId(actor.personId(), HouseholdStatus.ACTIVE, on);
    }

    private long requireMyHousehold(ActiveAccount actor, LocalDate on) {
        return currentHouseholds(actor, on).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Active household not found"));
    }

    private void assertCurrentMembership(ActiveAccount actor, long householdId, LocalDate on) {
        if (!currentHouseholds(actor, on).contains(householdId)) {
            throw new ResourceNotFoundException("Active household not found");
        }
    }

    private ParkingCard newRequest(long householdId, Long personId, long actorId, ParkingVehicleType type,
                                   String plate, String description) {
        if (cards.existsByLicensePlateAndStatusIn(plate, OPEN_STATUSES)) {
            throw plateExists();
        }
        return new ParkingCard(householdId, personId, actorId, type, plate, clean(description), clock.instant());
    }

    private void activate(ParkingCard card, String cardNumber, LocalDate validFrom, String reason, long actorId) {
        card.approve(cardNumber, validFrom, reason, actorId, clock.instant());
        // Claim the unique open-plate reservation before the final check. A competing issue and
        // revoke can otherwise complete between a read that found no history and this activation.
        save(card);
        requireNoOverlappingPeriod(card.getLicensePlate(), card.getId(), validFrom);
        if (!cards.lockCardsWithOverlappingNumber(cardNumber, ParkingCardStatus.REVOKED, validFrom).isEmpty()) {
            throw new ConflictException("PARKING_CARD_NUMBER_EXISTS",
                    "Card number overlaps the effective period of another card");
        }
    }

    private void requireNoOverlappingPeriod(String plate, Long excludedId, LocalDate validFrom) {
        if (!cards.lockOverlappingPeriods(plate, ISSUED_STATUSES, excludedId, validFrom).isEmpty()) {
            throw new ConflictException("PARKING_CARD_PERIOD_OVERLAP",
                    "Another card for this license plate overlaps the requested effective period");
        }
    }

    private ParkingCardResponse publishDecision(ParkingCard card, Decision decision, String reason) {
        if (card.getRequestedByPersonId() != null) {
            events.publishEvent(new ParkingCardDecisionEvent(card.getId(), card.getRequestedByAccountId(),
                    decision, card.getVehicleType().name(), card.getLicensePlate(), card.getCardNumber(), reason));
        }
        return response(card);
    }

    private ParkingCard save(ParkingCard card) {
        try {
            return cards.saveAndFlush(card);
        } catch (DataIntegrityViolationException ex) {
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                    String name = violation.getConstraintName().replace("`", "");
                    if (name.endsWith("uq_parking_active_number")) {
                        throw new ConflictException("PARKING_CARD_NUMBER_EXISTS", "Card number is already in use");
                    }
                    if (name.endsWith("uq_parking_active_plate") || name.endsWith("uq_parking_reserved_plate")) {
                        throw plateExists();
                    }
                }
            }
            throw ex;
        }
    }

    private static ConflictException plateExists() {
        return new ConflictException("PARKING_CARD_PLATE_EXISTS", "License plate already has an active card or pending request");
    }

    private static ConflictException needsResidence() {
        return new ConflictException("PARKING_CARD_RESIDENCE_REQUIRED", "Household must occupy an apartment or penthouse");
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Parking card not found");
    }

    private static void requireStatus(ParkingCard card, ParkingCardStatus expected) {
        if (card.getStatus() != expected) {
            throw new ConflictException("PARKING_CARD_INVALID_STATUS", "Parking card cannot transition from its current status");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
    }

    private LocalDate defaultDate(LocalDate date) {
        return date == null ? today() : date;
    }

    private static PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("INVALID_PAGE", "Page or size is invalid");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String uppercase(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : cleaned.toUpperCase(Locale.ROOT);
    }

    private static ParkingCardResponse response(ParkingCard card) {
        return new ParkingCardResponse(card.getId(), card.getHouseholdId(), card.getRequestedByPersonId(),
                card.getRequestedByAccountId(), card.getVehicleType(), card.getLicensePlate(), card.getVehicleDescription(),
                card.getCardNumber(), card.isSuspended() ? ParkingCardStatus.SUSPENDED : card.getStatus(),
                card.getValidFrom(), card.getValidTo(), card.getRequestedAt(),
                card.getReviewedByAccountId(), card.getReviewedAt(), card.getReviewReason(), card.getRevokedByAccountId(),
                card.getRevokedAt(), card.getRevokeReason(), card.getVersion());
    }
}

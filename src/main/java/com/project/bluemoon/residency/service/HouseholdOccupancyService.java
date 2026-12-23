package com.project.bluemoon.residency.service;

import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitStatus;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.dto.response.OccupancyChangeResponse;
import com.project.bluemoon.residency.dto.response.OccupancyResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdOccupancyChange;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.entity.OccupancyChangeType;
import com.project.bluemoon.residency.entity.ParkingCard;
import com.project.bluemoon.residency.entity.ParkingCardStatus;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.residency.repository.ParkingCardRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HouseholdOccupancyService {
    private static final Logger log = LoggerFactory.getLogger(HouseholdOccupancyService.class);
    private static final String OCCUPANCY_ACTIVE_HOUSEHOLD_CONSTRAINT = "uq_occupancy_active_household";
    private static final String OCCUPANCY_ACTIVE_UNIT_CONSTRAINT = "uq_occupancy_active_unit";

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdOccupancyRepository occupancies;
    private final HouseholdOccupancyChangeRepository changes;
    private final ParkingCardRepository parkingCards;
    private final ResidencyLockCoordinator lockCoordinator;
    private final ResidencyDeadlockRetryExecutor writeExecutor;
    private final UnitLookup unitLookup;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public HouseholdOccupancyService(HouseholdRepository households,
                                     HouseholdMembershipRepository memberships,
                                     HouseholdOccupancyRepository occupancies,
                                     HouseholdOccupancyChangeRepository changes,
                                     ParkingCardRepository parkingCards,
                                     ResidencyLockCoordinator lockCoordinator,
                                     ResidencyDeadlockRetryExecutor writeExecutor,
                                     UnitLookup unitLookup,
                                     CurrentAccount currentAccount,
                                     Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.occupancies = occupancies;
        this.changes = changes;
        this.parkingCards = parkingCards;
        this.lockCoordinator = lockCoordinator;
        this.writeExecutor = writeExecutor;
        this.unitLookup = unitLookup;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    public OccupancyResponse moveIn(long householdId, MoveInRequest request) {
        return writeExecutor.executeReadCommitted(() -> moveInInTx(householdId, request));
    }

    private OccupancyResponse moveInInTx(long householdId, MoveInRequest request) {
        long actorId = currentAccount.requireActiveManager();
        Household household = activeHouseholdForUpdate(householdId);
        UnitSummary unit = eligibleUnitForRead(request.unitId());
        lockCoordinator.lockUnit(unit.id());
        requireAfterHeadStart(householdId, request.validFrom());
        if (!occupancies.findHouseholdOverlappingOpenEndIds(householdId, request.validFrom()).isEmpty()) {
            throw new ConflictException(
                    "HOUSEHOLD_OCCUPANCY_OVERLAP", "Household already has an overlapping occupancy period");
        }
        if (!occupancies.findUnitOverlappingOpenEndIds(unit.id(), request.validFrom()).isEmpty()) {
            throw new ConflictException(
                    "UNIT_OCCUPANCY_OVERLAP", "Unit already has an overlapping occupancy period");
        }
        Instant now = clock.instant();
        try {
            HouseholdOccupancy occupancy = occupancies.saveAndFlush(new HouseholdOccupancy(
                    household, unit.id(), request.validFrom(), actorId, now));
            HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                    household, OccupancyChangeType.MOVE_IN, request.validFrom(), null,
                    occupancy.getId(), actorId, now));
            occupancy.setOriginChangeId(change.getId());
            occupancies.flush();
            return toResponse(occupancy);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "OCCUPANCY_CONSTRAINT", "Occupancy data conflicts with existing constraints");
        }
    }

    public OccupancyResponse transfer(long householdId, TransferOccupancyRequest request) {
        return writeExecutor.executeReadCommitted(() -> transferInTx(householdId, request));
    }

    private OccupancyResponse transferInTx(long householdId, TransferOccupancyRequest request) {
        long actorId = currentAccount.requireActiveManager();
        Household household = activeHouseholdForUpdate(householdId);
        HouseholdOccupancy source = occupancies.findByHousehold_IdAndValidToIsNull(householdId)
                .orElseThrow(() -> new ConflictException(
                        "OCCUPANCY_NOT_OPEN", "Household does not have an open occupancy"));
        LocalDate on = request.transferDate();
        if (!on.isAfter(source.getValidFrom())) {
            throw new ConflictException(
                    "INVALID_OCCUPANCY_DATE", "Transfer date must be after previous occupancy start date");
        }
        if (source.getUnitId().equals(request.unitId())) {
            throw new ConflictException("SAME_UNIT", "Target unit must differ from current unit");
        }
        UnitSummary targetUnit = eligibleUnitForRead(request.unitId());
        lockCoordinator.lockUnit(targetUnit.id());
        if (!occupancies.findUnitOverlappingOpenEndIds(targetUnit.id(), on).isEmpty()) {
            throw new ConflictException(
                    "UNIT_OCCUPANCY_OVERLAP", "Target unit already has an overlapping occupancy period");
        }
        Instant now = clock.instant();
        try {
            source.end(on, actorId, now);
            occupancies.flush();
            HouseholdOccupancy target = occupancies.saveAndFlush(new HouseholdOccupancy(
                    household, targetUnit.id(), on, actorId, now));
            HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                    household, OccupancyChangeType.TRANSFER, on, source.getId(),
                    target.getId(), actorId, now));
            source.setEndedByChangeId(change.getId());
            target.setOriginChangeId(change.getId());
            occupancies.flush();
            return toResponse(target);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "OCCUPANCY_CONSTRAINT", "Occupancy data conflicts with existing constraints");
        }
    }

    public OccupancyResponse leave(long householdId, long occupancyId,
                                   LeaveOccupancyRequest request) {
        return writeExecutor.executeReadCommitted(() -> leaveInTx(householdId, occupancyId, request));
    }

    private OccupancyResponse leaveInTx(long householdId, long occupancyId,
                                        LeaveOccupancyRequest request) {
        long actorId = currentAccount.requireActiveManager();
        Household household = activeHouseholdForUpdate(householdId);
        HouseholdOccupancy occupancy = findOccupancy(householdId, occupancyId);
        if (occupancy.getValidTo() != null) {
            throw new ConflictException("OCCUPANCY_NOT_OPEN", "Occupancy has already ended");
        }
        if (!request.validTo().isAfter(occupancy.getValidFrom())) {
            throw new ConflictException(
                    "INVALID_OCCUPANCY_DATE", "Leave date must be after occupancy start date");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, TimeConstants.BUSINESS_ZONE);
        LocalDate cardStartCutoff = request.validTo().isAfter(today) ? request.validTo() : null;
        requireNoCardsLosingResidence(
                parkingCards.findCardsBlockingLeave(householdId, ParkingCardStatus.ACTIVE, cardStartCutoff));
        occupancy.end(request.validTo(), actorId, now);
        occupancies.flush();
        HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                household, OccupancyChangeType.LEAVE, request.validTo(), occupancyId,
                null, actorId, now));
        occupancy.setEndedByChangeId(change.getId());
        occupancies.flush();
        return toResponse(occupancy);
    }

    @Transactional(readOnly = true)
    public PageResponse<OccupancyResponse> listForHousehold(long householdId, LocalDate on, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        requirePage(page, size);
        findHousehold(householdId);
        Page<HouseholdOccupancy> result = occupancies.pageForHousehold(householdId, on, pageRequest(page, size));
        return toPage(result);
    }

    @Transactional(readOnly = true)
    public PageResponse<OccupancyResponse> listForUnit(long unitId, LocalDate on, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        requirePage(page, size);
        unitLookup.findSummary(unitId);
        Page<HouseholdOccupancy> result = occupancies.pageForUnit(unitId, on, pageRequest(page, size));
        return toPage(result);
    }

    @Transactional(readOnly = true)
    public PageResponse<OccupancyChangeResponse> listChanges(long householdId, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        requirePage(page, size);
        findHousehold(householdId);
        Page<HouseholdOccupancyChange> result = changes.findByHousehold_Id(householdId,
                PageRequest.of(page, size, Sort.by("recordedAt").ascending().and(Sort.by("id"))));
        return PageResponse.from(result, this::toChangeResponse);
    }

    public OccupancyChangeResponse cancel(long householdId, long changeId) {
        return writeExecutor.executeReadCommitted(() -> cancelInTx(householdId, changeId));
    }

    private OccupancyChangeResponse cancelInTx(long householdId, long changeId) {
        long actorId = currentAccount.requireActiveManager();
        activeHouseholdForUpdate(householdId);
        HouseholdOccupancyChange change = changes.findByIdAndHousehold_Id(changeId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Occupancy change not found"));
        if (change.getCancelledAt() != null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "Occupancy change is already cancelled");
        }
        if (!change.getEffectiveOn().isAfter(LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE)))) {
            throw new ConflictException(
                    "CANCELLATION_ALREADY_EFFECTIVE", "Scheduled occupancy change is already effective");
        }
        if (change.getType() == OccupancyChangeType.MOVE_IN) {
            cancelMoveIn(householdId, change);
        } else if (change.getType() == OccupancyChangeType.TRANSFER) {
            cancelTransfer(householdId, change);
        } else {
            cancelLeave(householdId, change);
        }
        change.cancel(actorId, clock.instant());
        changes.flush();
        return toChangeResponse(change);
    }

    private void cancelMoveIn(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy target = findOccupancy(householdId, change.getTargetOccupancyId());
        requireUnchangedTarget(target, change);
        requireNoCardsLosingResidence(parkingCards.findCardsLosingMoveIn(
                householdId, ParkingCardStatus.ACTIVE, target.getValidFrom(), target.getId()));
        occupancies.delete(target);
        occupancies.flush();
    }

    private static void requireNoCardsLosingResidence(List<ParkingCard> cards) {
        if (!cards.isEmpty()) {
            String cardLabels = cards.stream()
                    .map(card -> card.getCardNumber() + " (" + card.getLicensePlate() + ")")
                    .collect(Collectors.joining(", "));
            throw new ConflictException("OCCUPANCY_HAS_PARKING_CARDS",
                    "Revoke these active parking cards before removing their residence: " + cardLabels);
        }
    }

    private void cancelTransfer(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy target = findOccupancy(householdId, change.getTargetOccupancyId());
        HouseholdOccupancy source = findOccupancy(householdId, change.getSourceOccupancyId());
        requireUnchangedTarget(target, change);
        requireEndedByChange(source, change);
        lockCoordinator.lockUnit(source.getUnitId());
        occupancies.delete(target);
        occupancies.flush();
        requireNoOverlapForReopen(source);
        reopenWithOverlapGuard(householdId, source);
    }

    private void cancelLeave(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy source = findOccupancy(householdId, change.getSourceOccupancyId());
        requireEndedByChange(source, change);
        lockCoordinator.lockUnit(source.getUnitId());
        requireNoOverlapForReopen(source);
        reopenWithOverlapGuard(householdId, source);
    }

    private void reopenWithOverlapGuard(long householdId, HouseholdOccupancy source) {
        try {
            source.reopen();
            occupancies.flush();
        } catch (DataIntegrityViolationException ex) {
            if (ResidencyConstraintMatcher.isUniqueConstraintViolation(
                    ex, OCCUPANCY_ACTIVE_HOUSEHOLD_CONSTRAINT, OCCUPANCY_ACTIVE_UNIT_CONSTRAINT)) {
                throw new ConflictException(
                        "OCCUPANCY_OVERLAP",
                        "Cannot restore occupancy because it overlaps an existing occupancy period");
            }
            log.warn("Failed to reopen occupancy {} for household {} due to integrity constraint",
                    source.getId(), householdId, ex);
            throw ex;
        }
    }

    private void requireUnchangedTarget(HouseholdOccupancy target, HouseholdOccupancyChange change) {
        if (!change.getId().equals(target.getOriginChangeId()) || target.getValidTo() != null) {
            throw new ConflictException(
                    "CANCELLATION_DEPENDENCY", "Dependent occupancy changes must be cancelled first");
        }
    }

    private void requireEndedByChange(HouseholdOccupancy source, HouseholdOccupancyChange change) {
        if (!change.getId().equals(source.getEndedByChangeId())
                || !change.getEffectiveOn().equals(source.getValidTo())) {
            throw new ConflictException(
                    "CANCELLATION_DEPENDENCY", "Occupancy history has changed since this event");
        }
    }

    private void requireNoOverlapForReopen(HouseholdOccupancy source) {
        if (!occupancies.findHouseholdOverlappingOpenEndExceptIds(source.getHousehold().getId(),
                source.getId(), source.getValidFrom()).isEmpty()
                || !occupancies.findUnitOverlappingOpenEndExceptIds(source.getUnitId(),
                source.getId(), source.getValidFrom()).isEmpty()) {
            throw new ConflictException(
                    "OCCUPANCY_OVERLAP",
                    "Cannot restore occupancy because it overlaps an existing occupancy period");
        }
    }

    private void requireAfterHeadStart(long householdId, LocalDate on) {
        LocalDate firstHeadStart = memberships
                .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(householdId, MemberRole.HEAD)
                .stream().findFirst()
                .map(membership -> membership.getValidFrom())
                .orElseThrow(() -> new ConflictException("HOUSEHOLD_HEAD_MISSING", "Household has no head membership"));
        if (on.isBefore(firstHeadStart)) {
            throw new ConflictException(
                    "OCCUPANCY_BEFORE_HEAD", "Occupancy start date cannot be before household head start date");
        }
    }

    private UnitSummary eligibleUnitForRead(long unitId) {
        UnitSummary unit = unitLookup.findSummary(unitId);
        if (unit.status() != UnitStatus.ACTIVE
                || (unit.unitType() != UnitType.APARTMENT && unit.unitType() != UnitType.PENTHOUSE)) {
            throw new ConflictException(
                    "UNIT_NOT_RESIDENTIAL_ACTIVE", "Unit must be an active residential apartment or penthouse");
        }
        return unit;
    }

    private Household activeHouseholdForUpdate(long householdId) {
        Household household = households.findByIdForUpdate(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        if (household.getStatus() != HouseholdStatus.ACTIVE) {
            throw new ConflictException("HOUSEHOLD_CLOSED", "Household is already closed");
        }
        return household;
    }

    private Household findHousehold(long householdId) {
        return households.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
    }

    private HouseholdOccupancy findOccupancy(long householdId, long occupancyId) {
        return occupancies.findByIdAndHousehold_Id(occupancyId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household occupancy not found"));
    }

    private PageRequest pageRequest(int page, int size) {
        return PageRequest.of(page, size, Sort.by("validFrom").ascending().and(Sort.by("id")));
    }

    private void requirePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("INVALID_PAGE", "Page or size is invalid");
        }
    }

    private PageResponse<OccupancyResponse> toPage(Page<HouseholdOccupancy> result) {
        return PageResponse.from(result, this::toResponse);
    }

    private OccupancyResponse toResponse(HouseholdOccupancy occupancy) {
        return new OccupancyResponse(occupancy.getId(), occupancy.getHousehold().getId(),
                occupancy.getUnitId(), occupancy.getValidFrom(), occupancy.getValidTo(),
                occupancy.getRecordedByAccountId(), occupancy.getRecordedAt());
    }

    private OccupancyChangeResponse toChangeResponse(HouseholdOccupancyChange change) {
        return new OccupancyChangeResponse(change.getId(), change.getHousehold().getId(),
                change.getType(), change.getEffectiveOn(), change.getSourceOccupancyId(),
                change.getTargetOccupancyId(), change.getRecordedByAccountId(), change.getRecordedAt(),
                change.getCancelledByAccountId(), change.getCancelledAt());
    }
}

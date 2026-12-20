package com.project.bluemoon.property.service;

import com.project.bluemoon.property.dto.request.AssignBillingResponsibilityRequest;
import com.project.bluemoon.property.dto.request.ClosePeriodRequest;
import com.project.bluemoon.property.dto.request.RecordOwnershipRequest;
import com.project.bluemoon.property.dto.request.TransferOwnershipRequest;
import com.project.bluemoon.property.dto.response.BillingRecipientSnapshot;
import com.project.bluemoon.property.dto.response.BillingResponsibilityResponse;
import com.project.bluemoon.property.dto.response.UnitOwnershipResponse;
import com.project.bluemoon.property.entity.BillingResponsibilityEntity;
import com.project.bluemoon.property.entity.ResponsibilityType;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitOwnershipEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.shared.time.TimeConstants;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.property.api.BillingRecipient;
import com.project.bluemoon.property.api.UnitOwnershipSnapshot;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Propagation;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitOwnershipService {
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final UnitRepository units;
    private final UnitOwnershipRepository ownerships;
    private final BillingResponsibilityRepository responsibilities;
    private final PersonDirectory personDirectory;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public UnitOwnershipService(
            UnitRepository units,
            UnitOwnershipRepository ownerships,
            BillingResponsibilityRepository responsibilities,
            PersonDirectory personDirectory,
            CurrentAccount currentAccount,
            Clock clock) {
        this.units = units;
        this.ownerships = ownerships;
        this.responsibilities = responsibilities;
        this.personDirectory = personDirectory;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }
        /**
     * Contract cho notification: trả tập personId đang là chủ sở hữu hoặc người chịu phí
     * hiệu lực tại {@code effectiveDate} trên các căn đang ACTIVE trong {@code unitIds}.
     */
    @Transactional(readOnly = true)
    public Set<Long> findActiveOwnerAndBillingPersonIdsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate) {
        if (effectiveDate == null) {
            throw new IllegalArgumentException("effectiveDate must not be null");
        }
        if (unitIds == null || unitIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        List<Long> activeUnitIds = units.findIdsByStatusAndIdIn(UnitStatus.ACTIVE, normalizedIds);
        if (activeUnitIds.isEmpty()) {
            return Set.of();
        }

        Set<Long> personIds = new LinkedHashSet<>();
        personIds.addAll(
                ownerships.findEffectiveOwnerPersonIdsByUnitIdsOnDate(activeUnitIds, effectiveDate));
        personIds.addAll(
                responsibilities.findEffectiveResponsiblePersonIdsByUnitIdsOnDate(
                        activeUnitIds, effectiveDate));
        return Set.copyOf(personIds);
    }

    @Transactional(readOnly = true)
    public Set<Long> findEffectiveUnitIdsByOwnerPersonId(long personId, LocalDate effectiveDate) {
        if (effectiveDate == null) {
            throw new IllegalArgumentException("effectiveDate must not be null");
        }
        return Set.copyOf(ownerships.findEffectiveUnitIdsByOwnerPersonIdOnDate(personId, effectiveDate));
    }

    @Transactional(readOnly = true)
    public Set<Long> findEffectiveUnitIdsByBillingPersonId(long personId, LocalDate effectiveDate) {
        if (effectiveDate == null) {
            throw new IllegalArgumentException("effectiveDate must not be null");
        }
        return Set.copyOf(responsibilities.findEffectiveUnitIdsByResponsiblePersonIdOnDate(personId, effectiveDate));
    }

    @Transactional(readOnly = true)
    public Map<Long, List<UnitOwnershipSnapshot>> findEffectiveOwnershipsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate) {
        if (effectiveDate == null) {
            throw new IllegalArgumentException("effectiveDate must not be null");
        }
        if (unitIds == null || unitIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<UnitOwnershipSnapshot>> byUnit = new java.util.LinkedHashMap<>();
        for (UnitOwnershipEntity o : ownerships.findEffectiveByUnitIdsOnDate(normalizedIds, effectiveDate)) {
            byUnit.computeIfAbsent(o.getUnitId(), k -> new ArrayList<>())
                    .add(new UnitOwnershipSnapshot(
                            o.getUnitId(),
                            o.getOwnerPersonId(),
                            o.getSharePercentage(),
                            o.getValidFrom(),
                            o.getValidTo()));
        }
        return byUnit;
    }

    @Transactional
    public UnitOwnershipResponse recordOwnership(long unitId, RecordOwnershipRequest request) {
        long actorId = currentAccount.requireActiveManager();
        validateEffectiveDates(request.validFrom(), request.validTo());

        UnitEntity unit = lockRequiredActiveUnit(unitId);
        requirePersonExists(request.ownerPersonId());

        if (ownerships.existsOverlappingForSameOwner(
                unit.getId(), request.ownerPersonId(), request.validFrom(), request.validTo())) {
            throw new ConflictException(
                    PropertyErrors.OWNERSHIP_OVERLAP,
                    "Owner already has an overlapping ownership period on this unit");
        }

        List<BillingResponsibilityEntity> existingResponsibilities =
                responsibilities.findAllByUnitIdOrderByTimeline(unitId);
        boolean hasOverlappingBuildingTenant = existingResponsibilities.stream()
                .filter(r -> r.getResponsibilityType() == ResponsibilityType.BUILDING_TENANT)
                .anyMatch(r -> overlaps(
                        r.getValidFrom(), r.getValidTo(), request.validFrom(), request.validTo()));
        if (hasOverlappingBuildingTenant) {
            throw new ConflictException(
                    PropertyErrors.BUILDING_TENANT_CONFLICT,
                    "Cannot record ownership overlapping an active BUILDING_TENANT period");
        }

        if (request.sharePercentage() != null) {
            validateTotalShareDoesNotExceedHundred(
                    unitId, request.validFrom(), request.validTo(), request.sharePercentage());
        }

        UnitOwnershipEntity entity = new UnitOwnershipEntity(
                unit.getId(),
                request.ownerPersonId(),
                request.sharePercentage(),
                request.validFrom(),
                request.validTo(),
                actorId,
                clock.instant());
        return toOwnershipResponse(ownerships.saveAndFlush(entity));
    }

    @Transactional(readOnly = true)
    public List<UnitOwnershipResponse> listOwnerships(long unitId, LocalDate effectiveOn) {
        currentAccount.requireActiveViewer();
        if (!units.existsById(unitId)) {
            throw new ResourceNotFoundException("Unit", "id", unitId);
        }
        List<UnitOwnershipEntity> list = effectiveOn != null
                ? ownerships.findEffectiveByUnitIdOnDate(unitId, effectiveOn)
                : ownerships.findAllByUnitIdOrderByTimeline(unitId);
        return list.stream().map(this::toOwnershipResponse).toList();
    }

    @Transactional(readOnly = true)
    public UnitOwnershipResponse getOwnership(long unitId, long ownershipId) {
        currentAccount.requireActiveViewer();
        UnitOwnershipEntity entity = ownerships.findById(ownershipId)
                .filter(o -> o.getUnitId().equals(unitId))
                .orElseThrow(() -> new ResourceNotFoundException("UnitOwnership", "id", ownershipId));
        return toOwnershipResponse(entity);
    }

    @Transactional
    public UnitOwnershipResponse closeOwnership(
            long unitId, long ownershipId, ClosePeriodRequest request) {
        long actorId = currentAccount.requireActiveManager();
        LocalDate validTo = request.validTo();
        if (validTo.isAfter(todayInBusinessZone())) {
            throw new BusinessException(
                    PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, "validTo cannot be in the future");
        }

        lockRequiredActiveUnit(unitId);
        UnitOwnershipEntity entity = ownerships.findById(ownershipId)
                .filter(o -> o.getUnitId().equals(unitId))
                .orElseThrow(() -> new ResourceNotFoundException("UnitOwnership", "id", ownershipId));

        if (!validTo.isAfter(entity.getValidFrom())) {
            throw new BusinessException(
                    PropertyErrors.INVALID_EFFECTIVE_PERIOD,
                    "validTo must be strictly after validFrom");
        }
        if (entity.getValidTo() != null && !validTo.isBefore(entity.getValidTo())) {
            throw new ConflictException(
                    PropertyErrors.OWNERSHIP_ALREADY_CLOSED,
                    "Ownership already ends on or before requested validTo");
        }
        if (responsibilities.existsByOwnershipIdExceedingEnd(ownershipId, validTo)) {
            throw new ConflictException(
                    PropertyErrors.OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY,
                    "Close or adjust linked billing responsibility before closing ownership");
        }

        entity.closeAt(validTo, actorId, clock.instant());
        return toOwnershipResponse(ownerships.saveAndFlush(entity));
    }

    @Transactional
    public BillingResponsibilityResponse assignBillingResponsibility(
        long unitId, AssignBillingResponsibilityRequest request) {
        long actorId = currentAccount.requireActiveManager();
        validateEffectiveDates(request.validFrom(), request.validTo());

        UnitEntity unit = lockRequiredActiveUnit(unitId);
        requirePersonExists(request.responsiblePersonId());

        if (responsibilities.existsOverlappingByUnitId(
                unit.getId(), request.validFrom(), request.validTo())) {
            throw new ConflictException(
                    PropertyErrors.BILLING_RESPONSIBILITY_OVERLAP,
                    "Unit already has an overlapping billing responsibility period");
        }

        Long ownershipId = request.ownershipId();
        String evidenceRef = normalizeNullableText(request.evidenceRef());

        if (request.responsibilityType() == ResponsibilityType.OWNER) {
            if (ownershipId == null) {
                throw new BusinessException(
                        PropertyErrors.OWNERSHIP_ID_REQUIRED,
                        "ownershipId is required when responsibilityType is OWNER");
            }
            UnitOwnershipEntity ownership = ownerships.findById(ownershipId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "UnitOwnership", "id", ownershipId));
            if (!ownership.getUnitId().equals(unitId)
                    || !ownership.getOwnerPersonId().equals(request.responsiblePersonId())) {
                throw new ConflictException(
                        PropertyErrors.OWNERSHIP_MISMATCH,
                        "Ownership record does not belong to the specified unit and person");
            }
            if (!ownership.coversPeriod(request.validFrom(), request.validTo())) {
                throw new ConflictException(
                        PropertyErrors.RESPONSIBILITY_OUTSIDE_OWNERSHIP,
                        "Billing responsibility period must fall within the ownership period");
            }
        } else {
            if (ownershipId != null) {
                throw new BusinessException(
                        PropertyErrors.BUILDING_TENANT_FORBIDS_OWNERSHIP,
                        "ownershipId must be null when responsibilityType is BUILDING_TENANT");
            }
            if (evidenceRef == null) {
                throw new BusinessException(
                        PropertyErrors.EVIDENCE_REQUIRED,
                        "evidenceRef is required for BUILDING_TENANT");
            }
            List<UnitOwnershipEntity> overlappingOwners = ownerships.findOverlappingByUnitId(
                    unitId, request.validFrom(), request.validTo());
            if (!overlappingOwners.isEmpty()) {
                throw new ConflictException(
                        PropertyErrors.UNIT_HAS_OWNER_IN_PERIOD,
                        "BUILDING_TENANT is not allowed when unit has owners in the period (L-03)");
            }
        }

        BillingResponsibilityEntity entity = new BillingResponsibilityEntity(
                unit.getId(),
                request.responsiblePersonId(),
                request.responsibilityType(),
                ownershipId,
                request.validFrom(),
                request.validTo(),
                evidenceRef,
                actorId,
                clock.instant());
        return toResponsibilityResponse(responsibilities.saveAndFlush(entity));
    }

    @Transactional(readOnly = true)
    public List<BillingResponsibilityResponse> listBillingResponsibilities(
            long unitId, LocalDate effectiveOn) {
        currentAccount.requireActiveViewer();
        if (!units.existsById(unitId)) {
            throw new ResourceNotFoundException("Unit", "id", unitId);
        }
        if (effectiveOn != null) {
            return responsibilities.findEffectiveByUnitIdOnDate(unitId, effectiveOn)
                    .map(r -> List.of(toResponsibilityResponse(r)))
                    .orElseGet(List::of);
        }
        return responsibilities.findAllByUnitIdOrderByTimeline(unitId).stream()
                .map(this::toResponsibilityResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public BillingResponsibilityResponse getBillingResponsibility(
            long unitId, long responsibilityId) {
        currentAccount.requireActiveViewer();
        BillingResponsibilityEntity entity = responsibilities.findById(responsibilityId)
                .filter(r -> r.getUnitId().equals(unitId))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "BillingResponsibility", "id", responsibilityId));
        return toResponsibilityResponse(entity);
    }

    @Transactional
    public BillingResponsibilityResponse closeBillingResponsibility(
            long unitId, long responsibilityId, ClosePeriodRequest request) {
        long actorId = currentAccount.requireActiveManager();
        LocalDate validTo = request.validTo();
        if (validTo.isAfter(todayInBusinessZone())) {
            throw new BusinessException(
                    PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, "validTo cannot be in the future");
        }

        lockRequiredActiveUnit(unitId);
        BillingResponsibilityEntity entity = responsibilities.findById(responsibilityId)
                .filter(r -> r.getUnitId().equals(unitId))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "BillingResponsibility", "id", responsibilityId));

        if (!validTo.isAfter(entity.getValidFrom())) {
            throw new BusinessException(
                    PropertyErrors.INVALID_EFFECTIVE_PERIOD,
                    "validTo must be strictly after validFrom");
        }
        if (entity.getValidTo() != null && !validTo.isBefore(entity.getValidTo())) {
            throw new ConflictException(
                    PropertyErrors.BILLING_RESPONSIBILITY_ALREADY_CLOSED,
                    "Billing responsibility already ends on or before requested validTo");
        }

        entity.closeAt(validTo, actorId, clock.instant());
        return toResponsibilityResponse(responsibilities.saveAndFlush(entity));
    }

    @Transactional
    public List<UnitOwnershipResponse> transferOwnership(
            long unitId, TransferOwnershipRequest request) {
        long actorId = currentAccount.requireActiveManager();
        LocalDate transferDate = request.transferDate();
        if (transferDate.isAfter(todayInBusinessZone())) {
            throw new BusinessException(
                    PropertyErrors.EFFECTIVE_DATE_IN_FUTURE,
                    "Transfer date cannot be in the future");
        }

        UnitEntity unit = lockRequiredActiveUnit(unitId);

        List<UnitOwnershipEntity> currentOwners =
                ownerships.findEffectiveByUnitIdOnDate(unitId, transferDate);
        if (currentOwners.isEmpty()) {
            throw new ConflictException(
                    PropertyErrors.NO_ACTIVE_OWNERSHIP_TO_TRANSFER,
                    "Unit has no effective ownership on transferDate to transfer from");
        }

        List<UnitOwnershipEntity> allUnitOwnerships =
                ownerships.findAllByUnitIdOrderByTimeline(unitId);
        for (UnitOwnershipEntity existing : allUnitOwnerships) {
            if (!existing.getValidFrom().isBefore(transferDate)) {
                throw new ConflictException(
                        PropertyErrors.INVALID_TRANSFER_DATE,
                        "Transfer date must be strictly after existing ownership validFrom dates");
            }
        }

        // I-1: Không cho chuyển nhượng lùi ngày nếu đã có kỳ chịu phí bắt đầu >= transferDate
        List<BillingResponsibilityEntity> allUnitResponsibilities =
                responsibilities.findAllByUnitIdOrderByTimeline(unitId);
        for (BillingResponsibilityEntity existingResp : allUnitResponsibilities) {
            if (!existingResp.getValidFrom().isBefore(transferDate)) {
                throw new ConflictException(
                        PropertyErrors.INVALID_TRANSFER_DATE,
                        "Transfer date must be strictly after existing billing responsibility validFrom dates");
            }
        }

        validateNewOwnersPayload(request);

        Instant now = clock.instant();
        responsibilities.findEffectiveByUnitIdOnDate(unitId, transferDate)
                .ifPresent(activeResp -> {
                    activeResp.closeAt(transferDate, actorId, now);
                    responsibilities.saveAndFlush(activeResp);
                });

        for (UnitOwnershipEntity oldOwner : currentOwners) {
            oldOwner.closeAt(transferDate, actorId, now);
        }
        ownerships.saveAllAndFlush(currentOwners);

        List<UnitOwnershipEntity> created = new ArrayList<>();
        UnitOwnershipEntity designatedRepresentativeOwnership = null;

        for (TransferOwnershipRequest.NewOwnerShare item : request.newOwners()) {
            UnitOwnershipEntity newOwnership = new UnitOwnershipEntity(
                    unit.getId(),
                    item.ownerPersonId(),
                    item.sharePercentage(),
                    transferDate,
                    null,
                    actorId,
                    now);
            UnitOwnershipEntity saved = ownerships.saveAndFlush(newOwnership);
            created.add(saved);
            if (request.billingResponsiblePersonId() != null
                    && request.billingResponsiblePersonId().equals(item.ownerPersonId())) {
                designatedRepresentativeOwnership = saved;
            }
        }

        if (request.billingResponsiblePersonId() != null) {
            BillingResponsibilityEntity newResp = new BillingResponsibilityEntity(
                    unit.getId(),
                    request.billingResponsiblePersonId(),
                    ResponsibilityType.OWNER,
                    designatedRepresentativeOwnership.getId(),
                    transferDate,
                    null,
                    normalizeNullableText(request.billingEvidenceRef()),
                    actorId,
                    now);
            responsibilities.saveAndFlush(newResp);
        }

        return created.stream().map(this::toOwnershipResponse).toList();
    }

    @Transactional(readOnly = true)
    public Optional<BillingRecipientSnapshot> findBillingRecipientForMonth(
            long unitId, YearMonth billingMonth) {
        return findBillingRecipientAt(unitId, billingMonth.atDay(1));
    }

    @Transactional(readOnly = true)
    public Optional<BillingRecipientSnapshot> findBillingRecipientAt(
            long unitId, LocalDate effectiveDate) {
        UnitEntity unit = units.findById(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));
        if (unit.getStatus() != UnitStatus.ACTIVE) {
            return Optional.empty();
        }
        return responsibilities.findEffectiveByUnitIdOnDate(unitId, effectiveDate)
                .map(resp -> new BillingRecipientSnapshot(
                        unit.getId(),
                        unit.getUnitCode(),
                        unit.getUnitType(),
                        unit.getBillableAreaM2(),
                        resp.getId(),
                        resp.getResponsiblePersonId(),
                        resp.getResponsibilityType(),
                        resp.getOwnershipId(),
                        resp.getValidFrom(),
                        resp.getValidTo()));
    }

    private UnitEntity lockRequiredActiveUnit(long unitId) {
        UnitEntity unit = units.lockById(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));
        if (unit.getStatus() != UnitStatus.ACTIVE) {
            throw new ConflictException(
                    PropertyErrors.UNIT_NOT_ACTIVE,
                    "Ownership and billing responsibility require an ACTIVE unit");
        }
        return unit;
    }

    private void requirePersonExists(Long personId) {
        personDirectory.requireExists(personId);
    }

    private void validateEffectiveDates(LocalDate validFrom, LocalDate validTo) {
        if (validFrom.isAfter(todayInBusinessZone())) {
            throw new BusinessException(
                    PropertyErrors.EFFECTIVE_DATE_IN_FUTURE, "validFrom cannot be in the future");
        }
        if (validTo != null && !validTo.isAfter(validFrom)) {
            throw new BusinessException(
                    PropertyErrors.INVALID_EFFECTIVE_PERIOD,
                    "validTo must be strictly after validFrom");
        }
    }

    private void validateTotalShareDoesNotExceedHundred(
            long unitId, LocalDate validFrom, LocalDate validTo, BigDecimal addedShare) {
        List<UnitOwnershipEntity> overlapping =
                ownerships.findOverlappingByUnitId(unitId, validFrom, validTo);

        // Kiểm tra tổng tỷ lệ tại từng mốc biên nơi tập sở hữu hiệu lực thay đổi trong [validFrom, validTo)
        Set<LocalDate> checkPoints = new HashSet<>();
        checkPoints.add(validFrom);
        for (UnitOwnershipEntity existing : overlapping) {
            LocalDate point = existing.getValidFrom();
            if (!point.isBefore(validFrom) && (validTo == null || point.isBefore(validTo))) {
                checkPoints.add(point);
            }
        }

        for (LocalDate point : checkPoints) {
            BigDecimal sumAtPoint = addedShare;
            for (UnitOwnershipEntity existing : overlapping) {
                if (existing.isEffectiveOn(point) && existing.getSharePercentage() != null) {
                    sumAtPoint = sumAtPoint.add(existing.getSharePercentage());
                }
            }
            if (sumAtPoint.compareTo(HUNDRED) > 0) {
                throw new ConflictException(
                        PropertyErrors.OWNERSHIP_SHARE_EXCEEDS_100,
                        "Total ownership share percentage cannot exceed 100%");
            }
        }
    }

    private void validateNewOwnersPayload(TransferOwnershipRequest request) {
        Set<Long> seenPersons = new HashSet<>();
        BigDecimal totalShare = BigDecimal.ZERO;
        for (TransferOwnershipRequest.NewOwnerShare owner : request.newOwners()) {
            if (!seenPersons.add(owner.ownerPersonId())) {
                throw new BusinessException(
                        PropertyErrors.DUPLICATE_NEW_OWNER,
                        "Duplicate ownerPersonId in transfer request: " + owner.ownerPersonId());
            }
            requirePersonExists(owner.ownerPersonId());
            if (owner.sharePercentage() != null) {
                totalShare = totalShare.add(owner.sharePercentage());
            }
        }
        if (totalShare.compareTo(HUNDRED) > 0) {
            throw new ConflictException(
                    PropertyErrors.OWNERSHIP_SHARE_EXCEEDS_100,
                    "Total ownership share percentage cannot exceed 100%");
        }
        if (request.billingResponsiblePersonId() != null
                && !seenPersons.contains(request.billingResponsiblePersonId())) {
            throw new BusinessException(
                    PropertyErrors.BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS,
                    "billingResponsiblePersonId must be one of the new owners");
        }
    }

    private static boolean overlaps(
            LocalDate start1, LocalDate end1, LocalDate start2, LocalDate end2) {
        boolean firstBeforeSecondEnd = end2 == null || start1.isBefore(end2);
        boolean secondBeforeFirstEnd = end1 == null || start2.isBefore(end1);
        return firstBeforeSecondEnd && secondBeforeFirstEnd;
    }

    private LocalDate todayInBusinessZone() {
        return LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
    }

    private static String normalizeNullableText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private UnitOwnershipResponse toOwnershipResponse(UnitOwnershipEntity e) {
        return new UnitOwnershipResponse(
                e.getId(),
                e.getUnitId(),
                e.getOwnerPersonId(),
                e.getSharePercentage(),
                e.getValidFrom(),
                e.getValidTo(),
                e.getRecordedAt(),
                e.getClosedByAccountId(),
                e.getClosedAt());
    }

    private BillingResponsibilityResponse toResponsibilityResponse(BillingResponsibilityEntity e) {
        return new BillingResponsibilityResponse(
                e.getId(),
                e.getUnitId(),
                e.getResponsiblePersonId(),
                e.getResponsibilityType(),
                e.getOwnershipId(),
                e.getValidFrom(),
                e.getValidTo(),
                e.getEvidenceRef(),
                e.getRecordedAt(),
                e.getClosedByAccountId(),
                e.getClosedAt());
    }
        /**
     * Contract công khai cho billing (không khóa dòng DB).
     */
    @Transactional(readOnly = true)
    public Optional<BillingRecipient> findBillingRecipientForMonthApi(
            long unitId, YearMonth billingMonth) {
        LocalDate effectiveDate = requireFirstDayOfMonth(billingMonth);
        UnitEntity unit = units.findById(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));
        return resolveBillingRecipient(unit, effectiveDate);
    }

    /**
     * Contract công khai cho billing với khóa chia sẻ FOR SHARE trên unit trong transaction đang mở.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<BillingRecipient> findBillingRecipientForMonthForShare(
            long unitId, YearMonth billingMonth) {
        LocalDate effectiveDate = requireFirstDayOfMonth(billingMonth);
        UnitEntity unit = units.findByIdForShare(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));
        return resolveBillingRecipient(unit, effectiveDate);
    }

    /**
     * Contract đọc hàng loạt cho batch generate-monthly của billing.
     */
    @Transactional(readOnly = true)
    public Map<Long, BillingRecipient> findBillingRecipientsForMonth(
            Collection<Long> unitIds, YearMonth billingMonth) {
        LocalDate effectiveDate = requireFirstDayOfMonth(billingMonth);
        if (unitIds == null || unitIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Map.of();
        }

        List<UnitEntity> activeUnits =
                units.findAllByStatusAndIdInOrderByIdAsc(UnitStatus.ACTIVE, normalizedIds);
        if (activeUnits.isEmpty()) {
            return Map.of();
        }

        Map<Long, UnitEntity> unitById = activeUnits.stream()
                .collect(Collectors.toMap(UnitEntity::getId, Function.identity()));
        List<BillingResponsibilityEntity> activeResponsibilities =
                responsibilities.findEffectiveByUnitIdsOnDate(unitById.keySet(), effectiveDate);

        Map<Long, BillingRecipient> result = new java.util.LinkedHashMap<>();
        for (BillingResponsibilityEntity resp : activeResponsibilities) {
            UnitEntity unit = unitById.get(resp.getUnitId());
            if (unit != null) {
                result.put(unit.getId(), toBillingRecipient(unit, resp));
            }
        }
        return Map.copyOf(result);
    }

    private Optional<BillingRecipient> resolveBillingRecipient(
            UnitEntity unit, LocalDate effectiveDate) {
        if (unit.getStatus() != UnitStatus.ACTIVE) {
            return Optional.empty();
        }
        return responsibilities.findEffectiveByUnitIdOnDate(unit.getId(), effectiveDate)
                .map(resp -> toBillingRecipient(unit, resp));
    }

    private static LocalDate requireFirstDayOfMonth(YearMonth billingMonth) {
        if (billingMonth == null) {
            throw new BusinessException(
                    PropertyErrors.INVALID_BILLING_MONTH, "billingMonth is required");
        }
        return billingMonth.atDay(1);
    }

    private static BillingRecipient toBillingRecipient(
            UnitEntity unit, BillingResponsibilityEntity resp) {
        return new BillingRecipient(
                unit.getId(),
                unit.getUnitCode(),
                com.project.bluemoon.property.api.UnitType.valueOf(unit.getUnitType().name()),
                unit.getBillableAreaM2(),
                resp.getId(),
                resp.getResponsiblePersonId(),
                com.project.bluemoon.property.api.ResponsibilityType.valueOf(
                        resp.getResponsibilityType().name()),
                resp.getOwnershipId(),
                resp.getValidFrom(),
                resp.getValidTo());
    }
}

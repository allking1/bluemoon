package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.property.api.UnitDetailSnapshot;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitOwnershipSnapshot;
import com.project.bluemoon.residency.dto.response.MyUnitOwnerView;
import com.project.bluemoon.residency.dto.response.MyUnitResponse;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tra cứu căn hộ của chính cư dân (USER).
 * Đặt tại {@code residency} (tầng 3) để tuân đúng chiều phụ thuộc {@code residency -> property.api}
 * và loại bỏ vòng phụ thuộc ngược {@code property -> residency}.
 */
@Service
@Transactional(readOnly = true)
public class MyUnitService {

    private final UnitLookup unitLookup;
    private final ResidencyReadService residencyReadService;
    private final PersonDirectory personDirectory;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public MyUnitService(
            UnitLookup unitLookup,
            ResidencyReadService residencyReadService,
            PersonDirectory personDirectory,
            CurrentAccount currentAccount,
            Clock clock) {
        this.unitLookup = unitLookup;
        this.residencyReadService = residencyReadService;
        this.personDirectory = personDirectory;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    public List<MyUnitResponse> listMyUnits() {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        Long personId = actor.personId();
        if (personId == null) {
            return List.of();
        }
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        ResidentUnitScope scope = resolveScope(personId, today);
        if (scope.allUnitIds().isEmpty()) {
            return List.of();
        }

        List<UnitDetailSnapshot> activeUnits = new ArrayList<>(
                unitLookup.findActiveUnitDetailsByIds(scope.allUnitIds()));
        activeUnits.sort(Comparator.comparing(UnitDetailSnapshot::unitCode).thenComparing(UnitDetailSnapshot::id));

        // Tải hàng loạt quyền sở hữu hiệu lực để tránh N+1 query theo từng căn.
        Set<Long> ownerUnitIds = new LinkedHashSet<>();
        for (UnitDetailSnapshot unit : activeUnits) {
            if (scope.ownerUnitIds().contains(unit.id())) {
                ownerUnitIds.add(unit.id());
            }
        }
        Map<Long, List<UnitOwnershipSnapshot>> ownersByUnitId = ownerUnitIds.isEmpty()
                ? Map.of()
                : unitLookup.findEffectiveOwnershipsByUnitIds(ownerUnitIds, today);

        Set<Long> ownerPersonIds = new LinkedHashSet<>();
        for (List<UnitOwnershipSnapshot> list : ownersByUnitId.values()) {
            for (UnitOwnershipSnapshot o : list) {
                if (o.ownerPersonId() != null) {
                    ownerPersonIds.add(o.ownerPersonId());
                }
            }
        }
        Map<Long, PersonSummary> summaries = ownerPersonIds.isEmpty()
                ? Map.of()
                : personDirectory.findSummariesByIds(ownerPersonIds);

        List<MyUnitResponse> result = new ArrayList<>(activeUnits.size());
        for (UnitDetailSnapshot unit : activeUnits) {
            result.add(toResponse(unit, scope, ownersByUnitId.get(unit.id()), summaries));
        }
        return result;
    }

    public MyUnitResponse getMyUnit(long unitId) {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        Long personId = actor.personId();
        if (personId == null) {
            throw new ResourceNotFoundException("Unit", "id", unitId);
        }
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        ResidentUnitScope scope = resolveScope(personId, today);
        if (!scope.allUnitIds().contains(unitId)) {
            throw new ResourceNotFoundException("Unit", "id", unitId);
        }

        List<UnitDetailSnapshot> found = unitLookup.findActiveUnitDetailsByIds(List.of(unitId));
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("Unit", "id", unitId);
        }
        UnitDetailSnapshot unit = found.getFirst();

        List<UnitOwnershipSnapshot> effectiveOwners = null;
        Map<Long, PersonSummary> summaries = Map.of();
        if (scope.ownerUnitIds().contains(unitId)) {
            effectiveOwners = unitLookup.findEffectiveOwnershipsByUnitIds(List.of(unitId), today)
                    .getOrDefault(unitId, List.of());
            Set<Long> ownerPersonIds = new LinkedHashSet<>();
            for (UnitOwnershipSnapshot o : effectiveOwners) {
                if (o.ownerPersonId() != null) {
                    ownerPersonIds.add(o.ownerPersonId());
                }
            }
            if (!ownerPersonIds.isEmpty()) {
                summaries = personDirectory.findSummariesByIds(ownerPersonIds);
            }
        }
        return toResponse(unit, scope, effectiveOwners, summaries);
    }

    private ResidentUnitScope resolveScope(long personId, LocalDate today) {
        Set<Long> ownerUnitIds = unitLookup.findEffectiveUnitIdsByOwnerPersonId(personId, today);
        Set<Long> billingUnitIds = unitLookup.findEffectiveUnitIdsByBillingPersonId(personId, today);
        Set<Long> residentUnitIds = Set.copyOf(
                residencyReadService.findActiveUnitIdsByResidentPersonId(personId, today));

        Set<Long> allUnitIds = new LinkedHashSet<>();
        allUnitIds.addAll(ownerUnitIds);
        allUnitIds.addAll(billingUnitIds);
        allUnitIds.addAll(residentUnitIds);
        return new ResidentUnitScope(ownerUnitIds, billingUnitIds, residentUnitIds, allUnitIds);
    }

    private static MyUnitResponse toResponse(
            UnitDetailSnapshot unit,
            ResidentUnitScope scope,
            List<UnitOwnershipSnapshot> effectiveOwners,
            Map<Long, PersonSummary> summaries) {
        long unitId = unit.id();
        boolean isOwner = scope.ownerUnitIds().contains(unitId);
        boolean isBilling = scope.billingUnitIds().contains(unitId);
        boolean isResident = scope.residentUnitIds().contains(unitId);

        List<String> relations = new ArrayList<>(3);
        if (isOwner) {
            relations.add("OWNER");
        }
        if (isBilling) {
            relations.add("BILLING_RESPONSIBLE");
        }
        if (isResident) {
            relations.add("RESIDENT");
        }

        List<MyUnitOwnerView> ownerViews = null;
        if (isOwner && effectiveOwners != null) {
            ownerViews = effectiveOwners.stream()
                    .map(o -> {
                        PersonSummary p = summaries.get(o.ownerPersonId());
                        String fullName = (p != null && p.fullName() != null && !p.fullName().isBlank())
                                ? p.fullName()
                                : "PERSON-" + o.ownerPersonId();
                        return new MyUnitOwnerView(
                                o.ownerPersonId(),
                                fullName,
                                o.sharePercentage(),
                                o.validFrom(),
                                o.validTo());
                    })
                    .toList();
        }

        return new MyUnitResponse(
                unitId,
                unit.unitCode(),
                unit.floorNumber(),
                unit.unitType(),
                unit.billableAreaM2(),
                unit.status(),
                unit.activatedAt(),
                relations,
                isBilling,
                isOwner,
                ownerViews);
    }

    private record ResidentUnitScope(
            Set<Long> ownerUnitIds,
            Set<Long> billingUnitIds,
            Set<Long> residentUnitIds,
            Set<Long> allUnitIds) {}
}

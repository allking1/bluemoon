package com.project.bluemoon.property.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.property.dto.response.MyUnitOwnerView;
import com.project.bluemoon.property.dto.response.MyUnitResponse;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitOwnershipEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.residency.api.ResidencyLookup;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tra cứu căn hộ của chính cư dân (USER).
 * Thực thi quy tắc bảo mật ẩn/hiện chủ sở hữu ngay tại backend:
 * chỉ chủ sở hữu hiện hành mới nhận được danh sách {@code owners} hiện hành (gồm cả đồng sở hữu);
 * người thuê lại, thuê trực tiếp từ chung cư ({@code BUILDING_TENANT}), thành viên sống cùng
 * hoặc chủ cũ đã chuyển nhượng đều nhận {@code canViewOwners = false, owners = null}.
 */
@Service
@Transactional(readOnly = true)
public class MyUnitService {

    private final UnitRepository units;
    private final UnitOwnershipRepository ownerships;
    private final BillingResponsibilityRepository responsibilities;
    private final ResidencyLookup residencyLookup;
    private final PersonDirectory personDirectory;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public MyUnitService(
            UnitRepository units,
            UnitOwnershipRepository ownerships,
            BillingResponsibilityRepository responsibilities,
            ResidencyLookup residencyLookup,
            PersonDirectory personDirectory,
            CurrentAccount currentAccount,
            Clock clock) {
        this.units = units;
        this.ownerships = ownerships;
        this.responsibilities = responsibilities;
        this.residencyLookup = residencyLookup;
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

        List<UnitEntity> activeUnits = new ArrayList<>(
                units.findAllByStatusAndIdInOrderByIdAsc(UnitStatus.ACTIVE, scope.allUnitIds()));
        activeUnits.sort(Comparator.comparing(UnitEntity::getUnitCode).thenComparing(UnitEntity::getId));

        Map<Long, List<UnitOwnershipEntity>> ownersByUnitId = new HashMap<>();
        Set<Long> ownerPersonIds = new LinkedHashSet<>();
        for (UnitEntity unit : activeUnits) {
            if (scope.ownerUnitIds().contains(unit.getId())) {
                List<UnitOwnershipEntity> effectiveOwners =
                        ownerships.findEffectiveByUnitIdOnDate(unit.getId(), today);
                ownersByUnitId.put(unit.getId(), effectiveOwners);
                for (UnitOwnershipEntity o : effectiveOwners) {
                    if (o.getOwnerPersonId() != null) {
                        ownerPersonIds.add(o.getOwnerPersonId());
                    }
                }
            }
        }
        Map<Long, PersonSummary> summaries = ownerPersonIds.isEmpty()
                ? Map.of()
                : personDirectory.findSummariesByIds(ownerPersonIds);

        List<MyUnitResponse> result = new ArrayList<>(activeUnits.size());
        for (UnitEntity unit : activeUnits) {
            result.add(toResponse(unit, scope, ownersByUnitId.get(unit.getId()), summaries));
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

        UnitEntity unit = units.findById(unitId)
                .filter(u -> u.getStatus() == UnitStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));

        List<UnitOwnershipEntity> effectiveOwners = null;
        Map<Long, PersonSummary> summaries = Map.of();
        if (scope.ownerUnitIds().contains(unitId)) {
            effectiveOwners = ownerships.findEffectiveByUnitIdOnDate(unitId, today);
            Set<Long> ownerPersonIds = new LinkedHashSet<>();
            for (UnitOwnershipEntity o : effectiveOwners) {
                if (o.getOwnerPersonId() != null) {
                    ownerPersonIds.add(o.getOwnerPersonId());
                }
            }
            if (!ownerPersonIds.isEmpty()) {
                summaries = personDirectory.findSummariesByIds(ownerPersonIds);
            }
        }
        return toResponse(unit, scope, effectiveOwners, summaries);
    }

    private ResidentUnitScope resolveScope(long personId, LocalDate today) {
        Set<Long> ownerUnitIds = new HashSet<>(
                ownerships.findEffectiveUnitIdsByOwnerPersonIdOnDate(personId, today));
        Set<Long> billingUnitIds = new HashSet<>(
                responsibilities.findEffectiveUnitIdsByResponsiblePersonIdOnDate(personId, today));
        Set<Long> residentUnitIds = new HashSet<>(
                residencyLookup.findActiveUnitIdsByResidentPersonId(personId, today));

        Set<Long> allUnitIds = new LinkedHashSet<>();
        allUnitIds.addAll(ownerUnitIds);
        allUnitIds.addAll(billingUnitIds);
        allUnitIds.addAll(residentUnitIds);
        return new ResidentUnitScope(ownerUnitIds, billingUnitIds, residentUnitIds, allUnitIds);
    }

    private static MyUnitResponse toResponse(
            UnitEntity unit,
            ResidentUnitScope scope,
            List<UnitOwnershipEntity> effectiveOwners,
            Map<Long, PersonSummary> summaries) {
        long unitId = unit.getId();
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
                        PersonSummary p = summaries.get(o.getOwnerPersonId());
                        String fullName = (p != null && p.fullName() != null && !p.fullName().isBlank())
                                ? p.fullName()
                                : "PERSON-" + o.getOwnerPersonId();
                        return new MyUnitOwnerView(
                                o.getOwnerPersonId(),
                                fullName,
                                o.getSharePercentage(),
                                o.getValidFrom(),
                                o.getValidTo());
                    })
                    .toList();
        }

        return new MyUnitResponse(
                unitId,
                unit.getUnitCode(),
                unit.getFloorNumber(),
                unit.getUnitType(),
                unit.getBillableAreaM2(),
                unit.getStatus(),
                unit.getActivatedAt(),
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

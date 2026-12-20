package com.project.bluemoon.property.api;

import com.project.bluemoon.property.service.UnitOwnershipService;
import com.project.bluemoon.property.service.UnitService;

import java.time.LocalDate;

import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
@Component
class UnitLookupImpl implements UnitLookup {
    private final UnitService unitService;
    private final UnitOwnershipService unitOwnershipService;

    UnitLookupImpl(UnitService unitService, UnitOwnershipService unitOwnershipService) {
        this.unitService = unitService;
        this.unitOwnershipService = unitOwnershipService;
    }

    @Override
    public UnitSummary findSummary(long unitId) {
        return unitService.findSummary(unitId);
    }

    @Override 
    public List<Long> findActiveUnitIdsByFloors(Collection<Integer> floorNumbers) {
        return unitService.findActiveUnitIdsByFloors(floorNumbers);
    }

    @Override
    public Set<Long> filterActiveUnitIds(Collection<Long> unitIds) {
        return unitService.filterActiveUnitIds(unitIds);
    }
    @Override
    public Set<Long> findActiveOwnerAndBillingPersonIdsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate) {
        return unitOwnershipService.findActiveOwnerAndBillingPersonIdsByUnitIds(
                unitIds, effectiveDate);
    }

    @Override
    public Set<Long> findEffectiveUnitIdsByOwnerPersonId(long personId, LocalDate effectiveDate) {
        return unitOwnershipService.findEffectiveUnitIdsByOwnerPersonId(personId, effectiveDate);
    }

    @Override
    public Set<Long> findEffectiveUnitIdsByBillingPersonId(long personId, LocalDate effectiveDate) {
        return unitOwnershipService.findEffectiveUnitIdsByBillingPersonId(personId, effectiveDate);
    }

    @Override
    public List<UnitDetailSnapshot> findActiveUnitDetailsByIds(Collection<Long> unitIds) {
        return unitService.findActiveUnitDetailsByIds(unitIds);
    }

    @Override
    public Map<Long, List<UnitOwnershipSnapshot>> findEffectiveOwnershipsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate) {
        return unitOwnershipService.findEffectiveOwnershipsByUnitIds(unitIds, effectiveDate);
    }
}

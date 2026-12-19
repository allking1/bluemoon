package com.project.bluemoon.residency.api;

import com.project.bluemoon.residency.service.ResidencyReadService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class ResidencyLookupImpl implements ResidencyLookup {

    private final ResidencyReadService residencyReadService;

    ResidencyLookupImpl(ResidencyReadService residencyReadService) {
        this.residencyReadService = residencyReadService;
    }

    @Override
    public Set<Long> filterActiveHouseholdIds(Collection<Long> householdIds) {
        return residencyReadService.filterActiveHouseholdIds(householdIds);
    }

    @Override
    public Set<Long> findActiveMemberPersonIdsByHouseholdIds(
            Collection<Long> householdIds, LocalDate effectiveOn) {
        return residencyReadService.findActiveMemberPersonIdsByHouseholdIds(householdIds, effectiveOn);
    }

    @Override
    public Set<Long> findActiveResidentPersonIdsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveOn) {
        return residencyReadService.findActiveResidentPersonIdsByUnitIds(unitIds, effectiveOn);
    }

    @Override
    public Optional<Long> findActiveHouseholdIdByPersonId(long personId, LocalDate effectiveOn) {
        return residencyReadService.findActiveHouseholdIdByPersonId(personId, effectiveOn);
    }

    @Override
    public Set<Long> findActiveUnitIdsByResidentPersonId(long personId, LocalDate effectiveOn) {
        return residencyReadService.findActiveUnitIdsByResidentPersonId(personId, effectiveOn);
    }
}

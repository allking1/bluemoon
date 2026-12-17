package com.project.bluemoon.residency.api;

import com.project.bluemoon.residency.service.HouseholdService;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

@Component
class HouseholdLookupImpl implements HouseholdLookup {

    private final HouseholdService householdService;

    HouseholdLookupImpl(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @Override
    public HouseholdEligibility findEligibilityOn(long householdId, LocalDate effectiveOn) {
        return householdService.findEligibilityOn(householdId, effectiveOn);
    }

    @Override
    public HouseholdEligibility findEligibilityOnForShare(long householdId, LocalDate effectiveOn) {
        return householdService.findEligibilityOnForShare(householdId, effectiveOn);
    }
}

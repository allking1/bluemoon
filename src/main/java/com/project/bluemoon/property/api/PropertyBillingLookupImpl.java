package com.project.bluemoon.property.api;

import com.project.bluemoon.property.service.UnitOwnershipService;
import com.project.bluemoon.property.service.UnitService;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class PropertyBillingLookupImpl implements PropertyBillingLookup {
    private final UnitService unitService;
    private final UnitOwnershipService unitOwnershipService;

    PropertyBillingLookupImpl(UnitService unitService, UnitOwnershipService unitOwnershipService) {
        this.unitService = unitService;
        this.unitOwnershipService = unitOwnershipService;
    }

    @Override
    public List<UnitSummary> findAllActiveUnits() {
        return unitService.findAllActiveSummaries();
    }

    @Override
    public Optional<BillingRecipient> findBillingRecipientForMonth(long unitId, YearMonth billingMonth) {
        return unitOwnershipService.findBillingRecipientForMonthApi(unitId, billingMonth);
    }

    @Override
    public Optional<BillingRecipient> findBillingRecipientForMonthForShare(
            long unitId, YearMonth billingMonth) {
        return unitOwnershipService.findBillingRecipientForMonthForShare(unitId, billingMonth);
    }

    @Override
    public Map<Long, BillingRecipient> findBillingRecipientsForMonth(
            Collection<Long> unitIds, YearMonth billingMonth) {
        return unitOwnershipService.findBillingRecipientsForMonth(unitIds, billingMonth);
    }
}

package com.project.bluemoon.property.api;

import com.project.bluemoon.property.service.UnitService;
import org.springframework.stereotype.Component;

@Component
class UnitLookupImpl implements UnitLookup {
    private final UnitService unitService;

    UnitLookupImpl(UnitService unitService) {
        this.unitService = unitService;
    }

    @Override
    public UnitSummary findSummary(long unitId) {
        return unitService.findSummary(unitId);
    }
}

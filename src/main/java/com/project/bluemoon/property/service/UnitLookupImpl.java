package com.project.bluemoon.property.service;

import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitStatus;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitLookupImpl implements UnitLookup {
    private final UnitRepository units;

    public UnitLookupImpl(UnitRepository units) {
        this.units = units;
    }

    @Override
    @Transactional(readOnly = true)
    public UnitSummary findSummary(long unitId) {
        UnitEntity unit = units.findById(unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", "id", unitId));
        return new UnitSummary(
                unit.getId(),
                unit.getUnitCode(),
                UnitType.valueOf(unit.getUnitType().name()),
                unit.getBillableAreaM2(),
                UnitStatus.valueOf(unit.getStatus().name()));
    }
}
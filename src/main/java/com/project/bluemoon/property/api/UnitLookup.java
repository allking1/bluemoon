package com.project.bluemoon.property.api;

import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
public class UnitLookup {
    private final UnitRepository units;

    public UnitLookup(UnitRepository units) {
        this.units = units;
    }

    /**
     * Đọc thông tin tóm tắt của một căn theo {@code unitId}.
     * Ném {@link ResourceNotFoundException} (404) nếu không tồn tại. Không khóa dòng DB.
     */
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

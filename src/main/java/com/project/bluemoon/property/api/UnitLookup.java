package com.project.bluemoon.property.api;

import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface UnitLookup {

    /**
     * Đọc thông tin tóm tắt của một căn theo {@code unitId}.
     * Ném {@link ResourceNotFoundException} (404) nếu không tồn tại. Không khóa dòng DB.
     */
    UnitSummary findSummary(long unitId);

    List<Long> findActiveUnitIdsByFloors(Collection<Integer> floorNumbers);

    Set<Long> filterActiveUnitIds(Collection<Long> unitIds);

    Set<Long> findActiveOwnerAndBillingPersonIdsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate);

    Set<Long> findEffectiveUnitIdsByOwnerPersonId(long personId, LocalDate effectiveDate);

    Set<Long> findEffectiveUnitIdsByBillingPersonId(long personId, LocalDate effectiveDate);

    List<UnitDetailSnapshot> findActiveUnitDetailsByIds(Collection<Long> unitIds);

    Map<Long, List<UnitOwnershipSnapshot>> findEffectiveOwnershipsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveDate);
}

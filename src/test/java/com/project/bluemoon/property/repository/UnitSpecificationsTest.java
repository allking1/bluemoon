package com.project.bluemoon.property.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Sql("/property/manager_account.sql")
@Transactional
class UnitSpecificationsTest {
    private static final long RECORDER_ID = 910006L;
    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");

    @Autowired
    private UnitRepository units;

    @Test
    void filtersByUnitCodeIgnoringCaseAndEscapesLikeWildcards() {
        units.saveAllAndFlush(List.of(
                unit("A%_101", (short) 1, UnitType.APARTMENT, UnitStatus.DRAFT),
                unit("AXX101", (short) 1, UnitType.APARTMENT, UnitStatus.DRAFT),
                unit("B-101", (short) 1, UnitType.APARTMENT, UnitStatus.DRAFT)));

        var result = units.findAll(UnitSpecifications.matches(
                new UnitSearchCriteria("a%_", null, null, null)));

        assertEquals(List.of("A%_101"),
                result.stream().map(UnitEntity::getUnitCode).toList());
    }

    @Test
    void combinesFloorTypeAndStatusFilters() {
        units.saveAllAndFlush(List.of(
                unit("P-301", (short) 3, UnitType.PENTHOUSE, UnitStatus.ACTIVE),
                unit("A-301", (short) 3, UnitType.APARTMENT, UnitStatus.ACTIVE),
                unit("P-302", (short) 3, UnitType.PENTHOUSE, UnitStatus.DRAFT),
                unit("P-401", (short) 4, UnitType.PENTHOUSE, UnitStatus.ACTIVE)));

        var result = units.findAll(UnitSpecifications.matches(
                new UnitSearchCriteria(null, (short) 3,
                        UnitType.PENTHOUSE, UnitStatus.ACTIVE)));

        assertEquals(List.of("P-301"),
                result.stream().map(UnitEntity::getUnitCode).toList());
    }

    @Test
    void emptyCriteriaReturnsAllUnits() {
        units.saveAllAndFlush(List.of(
                unit("A-101", (short) 1, UnitType.APARTMENT, UnitStatus.DRAFT),
                unit("P-201", (short) 2, UnitType.PENTHOUSE, UnitStatus.DRAFT)));

        var result = units.findAll(UnitSpecifications.matches(
                new UnitSearchCriteria(null, null, null, null)));

        assertEquals(2, result.size());
    }

    private static UnitEntity unit(
            String code, Short floor, UnitType type, UnitStatus status) {
        UnitEntity entity = new UnitEntity(
                code, floor, type, new BigDecimal("75.50"), RECORDER_ID, NOW);
        if (status == UnitStatus.ACTIVE) {
            entity.activate(NOW);
        }
        return entity;
    }
}

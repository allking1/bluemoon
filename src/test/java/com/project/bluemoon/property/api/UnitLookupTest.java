package com.project.bluemoon.property.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class UnitLookupTest {
    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");
    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitService unitService = new UnitService(
            units,
            mock(CurrentAccount.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UnitLookup lookup = new UnitLookupImpl(unitService);

    @Test
    void returnsPublicUnitSummaryForActiveUnit() {
        UnitEntity unit = new UnitEntity(
                "A-101",
                (short) 1,
                com.project.bluemoon.property.entity.UnitType.APARTMENT,
                new BigDecimal("75.50"),
                42L,
                NOW);
        ReflectionTestUtils.setField(unit, "id", 7L);
        unit.activate(NOW);
        when(units.findById(7L)).thenReturn(Optional.of(unit));

        UnitSummary summary = lookup.findSummary(7L);

        assertEquals(7L, summary.id());
        assertEquals("A-101", summary.unitCode());
        assertEquals(UnitType.APARTMENT, summary.unitType());
        assertEquals(new BigDecimal("75.50"), summary.billableAreaM2());
        assertEquals(UnitStatus.ACTIVE, summary.status());
    }

    @Test
    void throwsNotFoundWhenUnitDoesNotExist() {
        when(units.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> lookup.findSummary(99L));
    }
}

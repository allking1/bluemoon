package com.project.bluemoon.residency.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;

public interface ParkingCardLookup {
    /**
     * Counts approved cards at the requested date using historical primary occupancy.
     * Units with no effective cards are omitted.
     */
    Map<Long, UnitVehicleCounts> countEffectiveCardsByUnitOn(Collection<Long> unitIds, LocalDate effectiveOn);
}

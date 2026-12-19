package com.project.bluemoon.residency.api;

import com.project.bluemoon.residency.service.ParkingCardService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class ParkingCardLookupImpl implements ParkingCardLookup {
    private final ParkingCardService parkingCards;

    ParkingCardLookupImpl(ParkingCardService parkingCards) {
        this.parkingCards = parkingCards;
    }

    @Override
    public Map<Long, UnitVehicleCounts> countEffectiveCardsByUnitOn(
            Collection<Long> unitIds, LocalDate effectiveOn) {
        return parkingCards.countEffectiveCardsByUnitOn(unitIds, effectiveOn);
    }
}

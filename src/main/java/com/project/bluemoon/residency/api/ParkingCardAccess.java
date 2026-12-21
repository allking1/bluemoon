package com.project.bluemoon.residency.api;

import java.time.LocalDate;
import java.util.List;

/** Operations for billing to validate debt and change access in the same transaction. */
public interface ParkingCardAccess {
    record ResidencePeriod(long unitId, LocalDate validFrom, LocalDate validTo) {
        public boolean covers(long unit, LocalDate date) {
            return unit == unitId && !date.isBefore(validFrom) && (validTo == null || date.isBefore(validTo));
        }
    }

    record BillingContext(boolean motorbike, LocalDate validFrom, List<ResidencePeriod> residences) {}

    BillingContext lockForAccessChange(long cardId, boolean suspend);

    void changeAccess(long cardId, boolean suspend, String reason);
}

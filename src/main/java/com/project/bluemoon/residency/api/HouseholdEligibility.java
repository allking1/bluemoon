package com.project.bluemoon.residency.api;

import java.time.LocalDate;

/**
 * Household eligibility snapshot evaluated on a target effective date.
 *
 * @param householdId   unique household identifier
 * @param householdCode normalized household code
 * @param status        current lifecycle status of the household
 * @param startedOn     earliest {@code HEAD} membership {@code validFrom} date, or {@code null} if none exists
 * @param closedOn      first date on which the household is no longer valid, or {@code null} when active
 * @param effectiveOn   evaluated effective date
 * @param eligible      {@code true} when {@code effectiveOn} falls within {@code [startedOn, closedOn)}
 */
public record HouseholdEligibility(
        long householdId,
        String householdCode,
        HouseholdStatus status,
        LocalDate startedOn,
        LocalDate closedOn,
        LocalDate effectiveOn,
        boolean eligible) {
}

package com.project.bluemoon.residency.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

/**
 * Cross-module read contract for resolving household and unit resident person IDs in Residency.
 */
public interface ResidencyLookup {

    /**
     * Returns the subset of {@code householdIds} that exist and have {@code ACTIVE} status.
     *
     * <p>Read-only, acquires no row locks, and performs no HTTP role checks. Returns {@link Set#of()}
     * when {@code householdIds} is {@code null}, empty, or contains only {@code null} elements;
     * duplicate IDs and {@code null} elements are ignored.
     *
     * @param householdIds candidate household IDs
     * @return immutable set of existing {@code ACTIVE} household IDs
     */
    Set<Long> filterActiveHouseholdIds(Collection<Long> householdIds);

    /**
     * Returns distinct {@code personId}s of both {@code HEAD} and {@code MEMBER} memberships that are
     * effective on {@code effectiveOn} under {@code [validFrom, validTo)} within {@code ACTIVE}
     * households (including active households with no assigned unit).
     *
     * <p>Read-only, acquires no row locks, and performs no HTTP role checks. Callers should pass the
     * effective date in {@code Asia/Ho_Chi_Minh}. Returns {@link Set#of()} when {@code householdIds}
     * is {@code null}, empty, or contains only {@code null} elements.
     *
     * @param householdIds target household IDs
     * @param effectiveOn target effective date (must not be {@code null})
     * @return immutable set of distinct active member {@code personId}s
     * @throws IllegalArgumentException if {@code effectiveOn} is {@code null}
     */
    Set<Long> findActiveMemberPersonIdsByHouseholdIds(Collection<Long> householdIds, LocalDate effectiveOn);

    /**
     * Returns distinct {@code personId}s of members in {@code ACTIVE} households whose primary
     * occupancy in {@code unitIds} and household membership are both effective on {@code effectiveOn}
     * under {@code [validFrom, validTo)}.
     *
     * <p>On an occupancy transfer date, the previous occupancy has {@code validTo = effectiveOn}
     * (excluded) and the new occupancy has {@code validFrom = effectiveOn} (included), so members
     * are returned only for the new unit. Read-only, acquires no row locks, and performs no HTTP
     * role checks. Callers should pass the effective date in {@code Asia/Ho_Chi_Minh}. Returns
     * {@link Set#of()} when {@code unitIds} is {@code null}, empty, or contains only {@code null}
     * elements.
     *
     * @param unitIds target unit IDs
     * @param effectiveOn target effective date (must not be {@code null})
     * @return immutable set of distinct active resident {@code personId}s
     * @throws IllegalArgumentException if {@code effectiveOn} is {@code null}
     */
    Set<Long> findActiveResidentPersonIdsByUnitIds(Collection<Long> unitIds, LocalDate effectiveOn);
}
